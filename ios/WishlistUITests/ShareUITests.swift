import XCTest

/// The share extension's screen ("Wishlist" in the share sheet), shown by the app with `UITEST_SHARE` and the
/// mock backend. Once the sheet closes the app takes over, so the tests check the list for the new wish.
final class ShareUITests: WishlistUITestCase {
  private func launchShare(_ kind: String, signedIn: Bool = true, language: String = "en") {
    launch(signedInAs: signedIn ? .ada : nil, language: language, environment: ["UITEST_SHARE": kind])
  }

  /// "Add" is enabled once the page was read and the lists are loaded.
  private func addWhenReady() {
    let add = waitFor(element("share.add"))
    let enabled = expectation(for: NSPredicate(format: "isEnabled == true"), evaluatedWith: add)
    XCTAssertEqual(XCTWaiter().wait(for: [enabled], timeout: Self.defaultTimeout), .completed, "Add stays disabled")
    add.tap()
  }

  /// Waits until the share sheet has closed and the app's start page is shown, then opens the list.
  private func openChristmasAfterClosing() {
    // The share screen lists "Christmas 2026" too; wait until it made way for the app.
    waitForAbsence(element("share.edit"))
    waitFor(element("wishlists.add"))
    openList("Christmas 2026")
    waitFor(element("owner.shareURL"))
  }

  func testAddsSafariPageWithOneTap() {
    launchShare("page")
    waitFor(text("Snapshot Lamp"))
    // The list picker shows its rows as buttons, not plain text.
    waitFor(labeled("Christmas 2026"))
    waitFor(text("shop.example"))
    addWhenReady()
    openChristmasAfterClosing()
    reveal(text("Snapshot Lamp"))
  }

  func testEditsTheWishBeforeAdding() {
    launchShare("page")
    waitFor(text("Snapshot Lamp"))
    tap("share.edit")
    waitFor(text("All details found"))
    waitFor(reveal(element("editor.title")), toHaveValue: "Snapshot Lamp")
    type("Desk lamp", into: "editor.title", replacing: true)
    tap("editor.save")
    openChristmasAfterClosing()
    reveal(text("Desk lamp"))
    XCTAssertFalse(text("Snapshot Lamp").exists)
  }

  func testAddsLinkSharedFromAnotherApp() {
    launchShare("link")
    waitFor(text("Wireless Headphones"))
    addWhenReady()
    openChristmasAfterClosing()
    reveal(text("Wireless Headphones"))
  }

  func testCancelLeavesTheListUnchanged() {
    launchShare("page")
    waitFor(text("Snapshot Lamp"))
    button("Cancel").tap()
    openChristmasAfterClosing()
    reveal(text("Cookbook"))
    XCTAssertFalse(text("Snapshot Lamp").exists)
  }

  func testAsksToLogInToTheAppFirst() {
    launchShare("page", signedIn: false)
    waitFor(text("Log in to the Wishlist app first, then share the page again."))
    XCTAssertFalse(element("share.add").exists)
  }

  func testExplainsWhenThereIsNothingToAdd() {
    launchShare("nothing")
    waitFor(text("There's nothing to add here. Share a web page or a link."))
  }

  func testIsGerman() {
    launchShare("page", language: "de")
    waitFor(text("Snapshot Lamp"))
    waitFor(text("Zur Wunschliste hinzufügen"))
    addWhenReady()
    openChristmasAfterClosing()
    reveal(text("Snapshot Lamp"))
  }
}
