package cx.hein.wishlist.core

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

enum class Language(val nativeName: String, val defaultLocale: Locale) {
  De("Deutsch", Locale.GERMANY),
  En("English", Locale.US),
}

enum class DateStyle { Date, LongDate, DateTime }

/** Translations plus number and date formatting. The language follows Android, also when set per app. */
class L10n(preferred: List<Locale>) {
  /** The first supported language wins; everyone else gets English. */
  val language: Language
  /** Keeps the device region (de-AT, en-GB, …) when the language matches. */
  val locale: Locale

  init {
    val match = preferred.firstOrNull { it.language == "de" || it.language == "en" }
    language = if (match?.language == "de") Language.De else Language.En
    locale = match?.takeIf { it.country.isNotEmpty() } ?: language.defaultLocale
  }

  fun t(key: TKey, vararg params: Pair<String, Any?>): String {
    val values = params.toMap()
    val one = values["count"]?.toString() == "1"
    val template = when (language) {
      Language.De -> key.deOne.takeIf { one } ?: key.de
      Language.En -> key.enOne.takeIf { one } ?: key.en
    }
    return interpolate(template, values)
  }

  fun t(key: AppKey): String = if (language == Language.De) key.de else key.en

  // MARK: Formatting

  fun formatDate(value: String?, style: DateStyle = DateStyle.Date): String {
    if (value.isNullOrEmpty()) return ""
    val formatter = when (style) {
      DateStyle.Date -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
      DateStyle.LongDate -> DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
      DateStyle.DateTime -> DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    }.withLocale(locale)
    return runCatching {
      // Date-only values (event dates) are calendar days, not UTC instants.
      if (value.length == 10) LocalDate.parse(value).atStartOfDay().format(formatter)
      else Instant.parse(value).atZone(ZoneId.systemDefault()).format(formatter)
    }.getOrDefault("")
  }

  fun formatPrice(price: Double?, currency: String?): String {
    if (price == null) return ""
    val code = currency?.ifBlank { null } ?: "EUR"
    return runCatching {
      NumberFormat.getCurrencyInstance(locale).also { it.currency = Currency.getInstance(code.uppercase()) }.format(price)
    }.getOrElse { "$price $code" }
  }

  // MARK: Errors

  /** Translates the API's error `code`; unknown codes get a generic message. */
  fun errorMessage(error: Throwable): String = when (error) {
    is LocalizedAppException -> t(error.key)
    is ApiException.Offline -> t(TKey.ErrorsOFFLINE)
    is ApiException.Server ->
      TKey.find("errors.${error.code}")?.let { t(it, *error.params.toList().toTypedArray()) } ?: t(TKey.ErrorsUNKNOWN)
    else -> t(TKey.ErrorsUNKNOWN)
  }

  fun scrapeMessage(message: ScrapeMessage): String {
    val params = message.params.orEmpty().map { it.key to it.value.content }
    return TKey.find("scrape.msg.${message.code}")?.let { t(it, *params.toTypedArray()) } ?: message.message
  }

  fun priorityLabel(level: Int): String = TKey.find("priority.$level")?.let { t(it) }.orEmpty()

  companion object {
    fun interpolate(template: String, params: Map<String, Any?>): String =
      params.entries.fold(template) { text, (name, value) -> text.replace("{$name}", value.toString()) }
  }
}
