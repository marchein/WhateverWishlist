import Foundation
import Observation

/// State of the share sheet: reads the shared page, offers the user's lists and adds the wish.
@Observable
final class ShareModel {
  enum Phase: Equatable {
    case loading, signedOut, nothing, ready
    case added(Wishlist)
  }

  static let lastListKey = "wishlist.lastAddList"

  let app: AppModel
  @ObservationIgnored private let defaults: UserDefaults
  private(set) var phase: Phase = .loading
  private(set) var page = SharedPage()
  private(set) var result: ScrapeResult?
  private(set) var reading = false
  private(set) var lists: [Wishlist]?
  var selectedID: String?
  private(set) var saving = false

  init(app: AppModel, defaults: UserDefaults = .standard) {
    self.app = app
    self.defaults = defaults
  }

  var selected: Wishlist? { lists?.first { $0.id == selectedID } }
  var link: String? { result?.url ?? page.url }

  /// What the wish is called when the page gave no title: the shared text or the shop's address.
  var title: String {
    if let found = result?.title?.trimmed, !found.isEmpty { return String(found.prefix(300)) }
    if let text = page.text?.trimmed, !text.isEmpty { return String(text.prefix(300)) }
    guard let link, let host = URL(string: link)?.host() else { return "" }
    return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
  }

  func start(items: [NSExtensionItem]) async {
    guard phase == .loading else { return }
    page = await SharedPageLoader.load(items)
    guard app.isLoggedIn else {
      phase = .signedOut
      return
    }
    guard !page.isEmpty else {
      phase = .nothing
      return
    }
    phase = .ready
    let lists = Task { await loadLists() }
    await read()
    await lists.value
  }

  private func read() async {
    let input = page.scrapeInput
    guard !input.isEmpty else { return }
    reading = true
    defer { reading = false }
    do {
      result = try await app.api.scrape(String(input.prefix(4000)), page: page.snapshot)
    } catch {
      app.show(error: error)
    }
  }

  private func loadLists() async {
    do {
      let lists = try await app.api.listWishlists()
      self.lists = lists
      let last = defaults.string(forKey: Self.lastListKey)
      selectedID = lists.first { $0.id == last }?.id ?? lists.first?.id
    } catch {
      lists = []
      app.show(error: error)
    }
  }

  /// The wish as it is added with one tap.
  var itemInput: ItemInput {
    ItemInput(
      title: title,
      notes: nil,
      imageUrl: result?.image,
      price: result?.price,
      currency: result?.price == nil ? nil : (result?.currency ?? "EUR"),
      priority: 3,
      quantity: 1,
      links: link.map { [$0] } ?? [])
  }

  /// What the editor starts with when the user wants to change something first.
  var prefill: ScrapeResult {
    result
      ?? ScrapeResult(
        input: page.scrapeInput, url: link, finalUrl: nil, status: .failed, title: title.isEmpty ? nil : title,
        image: nil, price: nil, currency: nil, siteName: nil, sources: .init(), messages: [])
  }

  func add() async {
    guard let wishlist = selected, !saving, !reading, !title.isEmpty else { return }
    saving = true
    defer { saving = false }
    do {
      _ = try await app.api.createItem(wishlistID: wishlist.id, itemInput)
      finish(in: wishlist)
    } catch {
      app.show(error: error)
    }
  }

  func finish(in wishlist: Wishlist) {
    defaults.set(wishlist.id, forKey: Self.lastListKey)
    phase = .added(wishlist)
  }
}
