import Foundation
import UniformTypeIdentifiers

/// What the share sheet handed over: a page from Safari (captured by ExtensionPreprocessing.js), or a link
/// and text from another app.
nonisolated struct SharedPage: Equatable, Sendable {
  var url: String?
  /// The page as Safari shows it, reduced to what the scraper reads.
  var html: String?
  /// Text shared along with the link, e.g. a shop app's "Look what I found: …".
  var text: String?

  var isEmpty: Bool { url == nil && (text?.trimmed.isEmpty ?? true) }

  /// Like the web app's `scrapeInput`: the shared text plus the link, unless the text already contains it.
  var scrapeInput: String {
    guard let url else { return text?.trimmed ?? "" }
    guard let text = text?.trimmed, !text.isEmpty else { return url }
    return text.contains(url) ? text : "\(text) \(url)"
  }

  var snapshot: PageSnapshot? {
    guard let url, let html, !html.isEmpty else { return nil }
    return PageSnapshot(url: url, html: html)
  }
}

private nonisolated enum SharedValue: Sendable {
  case page(url: String?, html: String?)
  case url(String)
  case text(String)
}

enum SharedPageLoader {
  private static let types: [UTType] = [.propertyList, .url, .plainText]

  static func load(_ items: [NSExtensionItem]) async -> SharedPage {
    var page = SharedPage()
    var texts: [String] = []
    for item in items {
      if let text = item.attributedContentText?.string.trimmed, !text.isEmpty { texts.append(text) }
      for provider in item.attachments ?? [] {
        for type in types where provider.hasItemConformingToTypeIdentifier(type.identifier) {
          switch await value(of: provider, type: type.identifier) {
          case .page(let url, let html):
            page.url = page.url ?? url
            page.html = page.html ?? html
          case .url(let url):
            page.url = page.url ?? url
          case .text(let text):
            texts.append(text)
          case nil:
            break
          }
        }
      }
    }
    var unique: [String] = []
    for text in texts where !unique.contains(text) && text != page.url { unique.append(text) }
    page.text = unique.isEmpty ? nil : unique.joined(separator: " ")
    return page
  }

  private static func value(of provider: NSItemProvider, type: String) async -> SharedValue? {
    await withCheckedContinuation { continuation in
      load(provider, type: type) { continuation.resume(returning: $0) }
    }
  }

  /// Nonisolated so the completion handler isn't tied to the main actor; NSItemProvider calls it on a
  /// background queue.
  private nonisolated static func load(
    _ provider: NSItemProvider, type: String, completion: @escaping @Sendable (SharedValue?) -> Void
  ) {
    provider.loadItem(forTypeIdentifier: type, options: nil) { item, _ in
      completion(convert(item))
    }
  }

  private nonisolated static func convert(_ item: (any NSSecureCoding)?) -> SharedValue? {
    if let dictionary = item as? NSDictionary,
      let results = dictionary[NSExtensionJavaScriptPreprocessingResultsKey] as? NSDictionary
    {
      return .page(url: results["url"] as? String, html: results["html"] as? String)
    }
    if let url = item as? URL {
      return ["http", "https"].contains(url.scheme?.lowercased() ?? "") ? .url(url.absoluteString) : nil
    }
    if let text = item as? String { return text.trimmed.isEmpty ? nil : .text(text.trimmed) }
    if let data = item as? Data, let text = String(data: data, encoding: .utf8), !text.trimmed.isEmpty {
      return .text(text.trimmed)
    }
    return nil
  }
}
