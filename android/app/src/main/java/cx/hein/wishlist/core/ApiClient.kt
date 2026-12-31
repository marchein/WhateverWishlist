package cx.hein.wishlist.core

import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

sealed class ApiException(message: String) : Exception(message) {
  /** The server could not be reached. */
  class Offline : ApiException("offline")
  class InvalidResponse : ApiException("invalid response")
  /** The API answered with an error; [code] is stable and translated by the app. */
  class Server(val status: Int, val code: String?, val params: Map<String, String> = emptyMap()) :
    ApiException("HTTP $status $code")
}

/** An error whose message is one of the shared translations. */
class LocalizedAppException(val key: TKey) : Exception(key.key)

/** Thin client for the WhateverWishlist REST API (see backend/src/routes). */
class ApiClient(private val config: AppConfig, private val http: OkHttpClient = OkHttpClient()) {
  /** JWT of the signed-in user; only ever sent to the configured API. */
  var token: String? = null
  /** Called when the API rejects the stored token (expired or revoked). */
  var onUnauthorized: () -> Unit = {}

  // Auth

  suspend fun health(): HealthResponse = call("GET", "/health", timeout = 10, authenticated = false)
  suspend fun register(email: String, password: String, displayName: String): AuthResponse =
    call("POST", "/auth/register", json(mapOf("email" to email, "password" to password, "displayName" to displayName)))
  suspend fun login(email: String, password: String): AuthResponse =
    call("POST", "/auth/login", json(mapOf("email" to email, "password" to password)))
  suspend fun me(): User = call("GET", "/auth/me")

  // Own wishlists

  suspend fun listWishlists(): List<Wishlist> = call("GET", "/wishlists")
  suspend fun listFollowedWishlists(): List<FollowedWishlist> = call("GET", "/wishlists/followed")
  suspend fun createWishlist(input: WishlistInput): Wishlist = call("POST", "/wishlists", json(input))
  suspend fun getWishlist(id: String): WishlistWithItems = call("GET", "/wishlists/${segment(id)}")
  suspend fun updateWishlist(id: String, input: WishlistInput): Wishlist =
    call("PATCH", "/wishlists/${segment(id)}", json(input))
  suspend fun setVisibility(id: String, isPublic: Boolean): Wishlist =
    call("PATCH", "/wishlists/${segment(id)}", json(mapOf("isPublic" to isPublic)))
  suspend fun deleteWishlist(id: String): Unit = call("DELETE", "/wishlists/${segment(id)}")
  suspend fun regenerateShareToken(id: String, keepFollowers: Boolean): Wishlist =
    call("POST", "/wishlists/${segment(id)}/share-token", json(mapOf("keepFollowers" to keepFollowers)))
  suspend fun listFollowers(id: String): List<Follower> = call("GET", "/wishlists/${segment(id)}/followers")
  suspend fun removeFollower(id: String, userId: String): Unit =
    call("DELETE", "/wishlists/${segment(id)}/followers/${segment(userId)}")

  suspend fun createItem(listId: String, input: ItemInput): Item =
    call("POST", "/wishlists/${segment(listId)}/items", json(input))
  suspend fun updateItem(listId: String, itemId: String, input: ItemInput): Item =
    call("PATCH", "/wishlists/${segment(listId)}/items/${segment(itemId)}", json(input))
  suspend fun deleteItem(listId: String, itemId: String): Unit =
    call("DELETE", "/wishlists/${segment(listId)}/items/${segment(itemId)}")

  /** Moves wishes to another own list, all or nothing. Returns how many were moved. */
  suspend fun moveItems(listId: String, itemIds: List<String>, targetId: String): Int =
    call<MoveResult>("POST", "/wishlists/${segment(listId)}/items/move", json(MoveInput(itemIds, targetId))).moved

  // Other people

  /** Servers before 1.6.0 don't know about following people. */
  suspend fun listFollowedUsers(): List<FollowedUser> = try {
    call("GET", "/users/followed")
  } catch (error: ApiException.Server) {
    if (error.status == 404) emptyList() else throw error
  }
  suspend fun getProfile(userId: String): UserProfile = call("GET", "/users/${segment(userId)}")
  suspend fun setFollowingUser(userId: String, follow: Boolean): FollowState =
    call(if (follow) "PUT" else "DELETE", "/users/${segment(userId)}/follow", if (follow) emptyJson else null)

  // Adding items

  suspend fun scrape(input: String): ScrapeResult = call("POST", "/scrape", json(mapOf("input" to input)), timeout = 45)
  suspend fun uploadImage(image: PreparedImage): UploadResponse {
    val body = MultipartBody.Builder().setType(MultipartBody.FORM)
      .addFormDataPart("image", "image.${image.extension}", image.data.toRequestBody(image.mimeType.toMediaType()))
      .build()
    return call("POST", "/uploads", body, timeout = 60)
  }

  // Shared (public) wishlists

  suspend fun getShared(token: String): SharedWishlist = call("GET", "/shared/${segment(token)}")
  suspend fun setFollowing(token: String, follow: Boolean): FollowState =
    call(if (follow) "PUT" else "DELETE", "/shared/${segment(token)}/follow", if (follow) emptyJson else null)
  suspend fun markPurchased(token: String, itemId: String, name: String, quantity: Int): Item =
    call("POST", "/shared/${segment(token)}/items/${segment(itemId)}/purchases", json(PurchaseInput(name, quantity)))
  suspend fun revertPurchase(token: String, purchaseId: String, name: String): Item =
    call("POST", "/shared/${segment(token)}/purchases/${segment(purchaseId)}/revert", json(mapOf("name" to name)))

  // Plumbing

  private val emptyJson get() = "{}".toRequestBody(jsonType)
  private inline fun <reified T> json(value: T): RequestBody = format.encodeToString(value).toRequestBody(jsonType)
  private fun segment(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

  private suspend inline fun <reified T> call(
    method: String, path: String, body: RequestBody? = null, timeout: Long = 30, authenticated: Boolean = true,
  ): T {
    val text = send(method, path, body, timeout, authenticated)
    if (T::class == Unit::class) return Unit as T
    return try {
      withContext(Dispatchers.Default) { format.decodeFromString<T>(text) }
    } catch (_: SerializationException) {
      throw ApiException.InvalidResponse()
    }
  }

  private suspend fun send(
    method: String, path: String, body: RequestBody?, timeout: Long, authenticated: Boolean,
  ): String {
    val sentToken = token.takeIf { authenticated }
    val request = Request.Builder().url(config.apiUrl + path).method(method, body).header("Accept", "application/json")
      .apply { if (sentToken != null) header("Authorization", "Bearer $sentToken") }
      .build()
    val client = http.newBuilder().callTimeout(timeout, TimeUnit.SECONDS).readTimeout(timeout, TimeUnit.SECONDS).build()
    val (status, text) = try {
      withContext(Dispatchers.IO) { client.newCall(request).await().use { it.code to it.body.string() } }
    } catch (_: IOException) {
      throw ApiException.Offline()
    }
    if (status in 200..299) return text
    val error = runCatching { format.decodeFromString<ErrorBody>(text) }.getOrNull()
    // Ignored when the user logged out or switched accounts meanwhile.
    if (status == 401 && sentToken != null && sentToken == token) onUnauthorized()
    throw ApiException.Server(status, error?.code, error?.params.orEmpty().mapValues { it.value.content })
  }

  @Serializable
  private data class ErrorBody(val code: String? = null, val params: Map<String, JsonPrimitive>? = null)

  companion object {
    val format = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json".toMediaType()
  }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
  continuation.invokeOnCancellation { cancel() }
  enqueue(object : Callback {
    override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
    override fun onResponse(call: Call, response: Response) =
      continuation.resume(response) { _, unused, _ -> unused.close() }
  })
}
