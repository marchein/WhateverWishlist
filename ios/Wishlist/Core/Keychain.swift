import Foundation
import Security

/// Stores the session token in the Keychain instead of UserDefaults.
///
/// The app and its share extension read the same item: both use the app's bundle ID as service and
/// write into the keychain access group from Info.plist (`WishlistKeychainGroup`, listed in both
/// targets' entitlements). Queries without an access group search every group the process may use, so
/// tokens saved by older versions (in the app's private group) are still found.
nonisolated enum Keychain {
  private static let service = appBundleID + ".session"

  private static var appBundleID: String {
    let configured = (Bundle.main.object(forInfoDictionaryKey: "WishlistAppBundleID") as? String)?.trimmed
    if let configured, !configured.isEmpty, !configured.hasPrefix("$(") { return configured }
    return Bundle.main.bundleIdentifier ?? "cx.hein.wishlist"
  }

  /// nil when the build has no team prefix (e.g. unsigned simulator builds); items then stay private.
  static let sharedGroup: String? = {
    guard let group = (Bundle.main.object(forInfoDictionaryKey: "WishlistKeychainGroup") as? String)?.trimmed,
      !group.isEmpty, !group.hasPrefix("."), !group.contains("$(")
    else { return nil }
    return group
  }()

  static func read(_ account: String) -> String? {
    read(account, group: nil)
  }

  static func write(_ value: String?, for account: String) {
    let query: [String: Any] = [
      kSecClass as String: kSecClassGenericPassword,
      kSecAttrService as String: service,
      kSecAttrAccount as String: account,
    ]
    // Without an access group this removes the item from every group, including the old private one.
    SecItemDelete(query as CFDictionary)
    guard let value else { return }
    var attributes = query
    attributes[kSecValueData as String] = Data(value.utf8)
    attributes[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
    if let sharedGroup {
      var shared = attributes
      shared[kSecAttrAccessGroup as String] = sharedGroup
      if SecItemAdd(shared as CFDictionary, nil) == errSecSuccess { return }
    }
    // Builds without the keychain sharing entitlement keep the token to the app.
    SecItemAdd(attributes as CFDictionary, nil)
  }

  /// Moves an item saved by an older version into the shared group, so the share extension sees it.
  static func share(_ account: String) {
    guard let sharedGroup, read(account, group: sharedGroup) == nil, let value = read(account) else { return }
    write(value, for: account)
  }

  private static func read(_ account: String, group: String?) -> String? {
    var query: [String: Any] = [
      kSecClass as String: kSecClassGenericPassword,
      kSecAttrService as String: service,
      kSecAttrAccount as String: account,
      kSecReturnData as String: true,
      kSecMatchLimit as String: kSecMatchLimitOne,
    ]
    if let group { query[kSecAttrAccessGroup as String] = group }
    var result: AnyObject?
    guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess, let data = result as? Data else {
      return nil
    }
    return String(data: data, encoding: .utf8)
  }
}
