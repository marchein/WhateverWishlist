import Foundation
import Testing
import UniformTypeIdentifiers

@testable import Wishlist

/// What Safari hands over after running ExtensionPreprocessing.js.
private func safariPage(url: String = "https://shop.example/lamp", title: String = "Snapshot Lamp") -> NSExtensionItem {
  let results: NSDictionary = ["url": url, "title": title, "html": "<title>\(title)</title>"]
  let item = NSExtensionItem()
  item.attachments = [
    NSItemProvider(
      item: [NSExtensionJavaScriptPreprocessingResultsKey: results] as NSDictionary,
      typeIdentifier: UTType.propertyList.identifier)
  ]
  return item
}

/// What a shop app typically shares: a link plus a sentence.
private func appShare(url: String, text: String?) -> NSExtensionItem {
  let item = NSExtensionItem()
  if let text { item.attributedContentText = NSAttributedString(string: text) }
  item.attachments = [NSItemProvider(item: URL(string: url)! as NSURL, typeIdentifier: UTType.url.identifier)]
  return item
}

@Suite struct SharedPageTests {
  @Test func scrapeInputAddsTheLinkOnce() {
    #expect(SharedPage(url: "https://s.example/p", text: "Lamp").scrapeInput == "Lamp https://s.example/p")
    #expect(SharedPage(url: "https://s.example/p", text: "Lamp https://s.example/p").scrapeInput == "Lamp https://s.example/p")
    #expect(SharedPage(url: "https://s.example/p", text: "  ").scrapeInput == "https://s.example/p")
    #expect(SharedPage(url: nil, text: "Just text").scrapeInput == "Just text")
  }

  @Test func snapshotNeedsAddressAndPage() {
    #expect(SharedPage(url: "https://s.example/p", html: "<title>x</title>").snapshot == PageSnapshot(url: "https://s.example/p", html: "<title>x</title>"))
    #expect(SharedPage(url: "https://s.example/p", html: "").snapshot == nil)
    #expect(SharedPage(url: nil, html: "<title>x</title>").snapshot == nil)
  }

  @Test func emptyMeansNothingToAdd() {
    #expect(SharedPage().isEmpty)
    #expect(SharedPage(text: " ").isEmpty)
    #expect(!SharedPage(text: "Lamp").isEmpty)
    #expect(!SharedPage(url: "https://s.example/p").isEmpty)
  }
}

@Suite struct SharedPageLoaderTests {
  @Test func readsSafarisCapturedPage() async {
    let page = await SharedPageLoader.load([safariPage()])
    #expect(page.url == "https://shop.example/lamp")
    #expect(page.html == "<title>Snapshot Lamp</title>")
  }

  @Test func readsLinkAndTextFromOtherApps() async {
    let page = await SharedPageLoader.load([appShare(url: "https://shop.example/p", text: "Look what I found")])
    #expect(page.url == "https://shop.example/p")
    #expect(page.html == nil)
    #expect(page.text == "Look what I found")
  }

  @Test func readsPlainTextWithoutLink() async {
    let item = NSExtensionItem()
    item.attachments = [NSItemProvider(item: "Red scarf" as NSString, typeIdentifier: UTType.plainText.identifier)]
    let page = await SharedPageLoader.load([item])
    #expect(page.url == nil)
    #expect(page.text == "Red scarf")
  }

  @Test func ignoresFilesAndDuplicateTexts() async {
    let item = NSExtensionItem()
    item.attributedContentText = NSAttributedString(string: "Lamp")
    item.attachments = [
      NSItemProvider(item: URL(fileURLWithPath: "/tmp/photo.jpg") as NSURL, typeIdentifier: UTType.url.identifier),
      NSItemProvider(item: "Lamp" as NSString, typeIdentifier: UTType.plainText.identifier),
    ]
    let page = await SharedPageLoader.load([item])
    #expect(page.url == nil)
    #expect(page.text == "Lamp")
  }
}

/// Runs the share sheet's logic against the in-app mock backend (shared state, so one test at a time).
@Suite(.serialized) struct ShareModelTests {
  let defaults: UserDefaults

  init() {
    defaults = UserDefaults(suiteName: "share-model-tests")!
    defaults.removePersistentDomain(forName: "share-model-tests")
  }

  private func makeApp(signedIn: Bool = true) -> AppModel {
    MockBackend.shared.reset(scenario: "standard")
    let configuration = URLSessionConfiguration.ephemeral
    configuration.protocolClasses = [MockURLProtocol.self]
    let app = AppModel(
      config: AppConfig(serverURL: URL(string: "https://wishlist.test")!), l10n: L10n(language: .en),
      session: URLSession(configuration: configuration), defaults: defaults, tokenStore: MemoryTokenStore())
    if signedIn, let login = MockBackend.shared.session(for: "ada") { app.setSession(login) }
    return app
  }

  @Test func asksSignedOutUsersToLogInFirst() async {
    let model = ShareModel(app: makeApp(signedIn: false), defaults: defaults)
    await model.start(items: [safariPage()])
    #expect(model.phase == .signedOut)
    #expect(MockBackend.shared.lastScrapePage == nil)
  }

  @Test func saysSoWhenThereIsNothingToAdd() async {
    let model = ShareModel(app: makeApp(), defaults: defaults)
    await model.start(items: [])
    #expect(model.phase == .nothing)
  }

  @Test func sendsTheCapturedPageAndAddsTheWishWithOneTap() async throws {
    let app = makeApp()
    let model = ShareModel(app: app, defaults: defaults)
    await model.start(items: [safariPage()])

    #expect(model.phase == .ready)
    #expect(MockBackend.shared.lastScrapePage == PageSnapshot(url: "https://shop.example/lamp", html: "<title>Snapshot Lamp</title>"))
    #expect(model.title == "Snapshot Lamp")
    #expect(model.selected?.id == "list-christmas")
    #expect(model.prefill == model.result)
    #expect(model.itemInput.links == ["https://shop.example/lamp"])
    #expect(model.itemInput.price == 49.9)
    #expect(model.itemInput.currency == "EUR")

    await model.add()
    guard case .added(let list) = model.phase else {
      Issue.record("Expected the wish to be added, got \(model.phase)")
      return
    }
    #expect(list.id == "list-christmas")
    #expect(defaults.string(forKey: ShareModel.lastListKey) == "list-christmas")
    let saved = try await app.api.getWishlist(id: "list-christmas")
    #expect(saved.items.contains { $0.title == "Snapshot Lamp" && $0.links == ["https://shop.example/lamp"] })
  }

  @Test func preselectsTheLastUsedList() async throws {
    let app = makeApp()
    let created = try await app.api.createWishlist(WishlistInput(title: "Birthday", description: nil, eventDate: nil))
    defaults.set(created.id, forKey: ShareModel.lastListKey)
    let model = ShareModel(app: app, defaults: defaults)
    await model.start(items: [appShare(url: "https://shop.example/headphones", text: nil)])
    #expect(model.selected?.id == created.id)
    // Without a snapshot the link is looked up as if it had been pasted.
    #expect(MockBackend.shared.lastScrapePage == nil)
    #expect(model.title == "Wireless Headphones")
  }

  @Test func startsOnlyOnce() async {
    let model = ShareModel(app: makeApp(), defaults: defaults)
    await model.start(items: [safariPage(title: "First")])
    await model.start(items: [safariPage(title: "Second")])
    #expect(model.title == "First")
  }

  @Test func movesWishesBetweenOwnLists() async throws {
    let api = makeApp().api
    let target = try await api.createWishlist(WishlistInput(title: "Birthday", description: nil, eventDate: nil))
    #expect(try await api.moveItems(wishlistID: "list-christmas", itemIDs: ["item-book", "item-socks"], to: target.id) == 2)
    #expect(try await api.getWishlist(id: "list-christmas").items.map(\.id) == ["item-cups"])
    let moved = try await api.getWishlist(id: target.id).items
    #expect(moved.map(\.id) == ["item-book", "item-socks"])
    #expect(moved.allSatisfy { $0.wishlistId == target.id && $0.purchases == nil })
    await #expect(throws: APIError.self) {
      try await api.moveItems(wishlistID: "list-christmas", itemIDs: ["item-cups", "item-book"], to: target.id)
    }
    #expect(try await api.getWishlist(id: "list-christmas").items.map(\.id) == ["item-cups"])
  }
}
