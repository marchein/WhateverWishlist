import XCTest

/// Ada manages her own list. Owners must never see purchase information.
final class OwnerUITests: WishlistUITestCase {
  override func setUp() async throws {
    try await super.setUp()
    launch(signedInAs: .ada)
  }

  private func openChristmas() {
    openList("Christmas 2026")
    waitFor(element("owner.shareURL"))
  }

  func testOwnListShowsWishesButNoPurchases() {
    openChristmas()
    XCTAssertEqual(element("owner.shareURL").label, "https://wishlist.test/s/\(Self.christmasToken)")
    reveal(text("Cookbook"))
    reveal(text("Espresso cups"))
    reveal(text("Wool socks"))
    XCTAssertFalse(element("status.Wool socks").exists)
    XCTAssertFalse(text("Bought").exists)
    XCTAssertFalse(text("Grandma").exists)
  }

  func testCreateWishlist() {
    tap("wishlists.add")
    type("Birthday", into: "createWishlist.title")
    tap("createWishlist.create")
    waitFor(element("owner.shareURL"))
    waitFor(element("owner.addFirst"))
    app.navigationBars.buttons.element(boundBy: 0).tap()
    waitFor(text("Birthday"))
  }

  func testAddWishFromPastedLink() {
    openChristmas()
    tap("owner.addWish")
    type("Look at this: https://shop.example/headphones", into: "editor.paste")
    tap("editor.fetch")
    waitFor(text("All details found"))
    // The form only builds rows on screen, and the fetched details push the title down; it also redraws
    // while filling in, so wait for the value instead of reading it once.
    waitFor(reveal(element("editor.title")), toHaveValue: "Wireless Headphones")
    tap("editor.save")
    reveal(text("Wireless Headphones"))
  }

  func testAddWishManually() {
    openChristmas()
    tap("owner.addWish")
    type("Board game", into: "editor.title")
    // The form only builds rows on screen; on small screens and iPad sheets the keyboard covers the rest.
    reveal(element("editor.price"))
    type("19,99", into: "editor.price")
    reveal(element("priority.5")).tap()
    reveal(element("editor.newLink"))
    type("shop.example/game", into: "editor.newLink")
    tap("editor.addLink")
    waitFor(labeled("shop.example"))
    tap("editor.save")
    reveal(text("Board game"))
  }

  func testTitleIsRequired() {
    openChristmas()
    tap("owner.addWish")
    tap("editor.save")
    expectToast(containing: "Please give your wish a title")
    tap("editor.cancel")
  }

  func testEditWish() {
    openChristmas()
    openList("Cookbook")
    type("Vegan cookbook", into: "editor.title", replacing: true)
    tap("editor.save")
    reveal(text("Vegan cookbook"))
    // The old row can still be fading out when the new title appears.
    waitForAbsence(text("Cookbook"))
  }

  func testDeleteWishFromEditor() {
    openChristmas()
    openList("Wool socks")
    scrollTo(element("editor.delete"))
    tap("editor.delete")
    confirm("Delete")
    waitForAbsence(text("Wool socks"))
  }

  func testDeleteWishBySwiping() {
    openChristmas()
    revealSwipeActions(of: app.cells.containing(.staticText, identifier: "Espresso cups").firstMatch, action: "Delete").tap()
    confirm("Delete")
    waitForAbsence(text("Espresso cups"))
  }

  func testPictureOpensShop() {
    openChristmas()
    reveal(element("picture.Espresso cups")).tap()
    waitFor(app.alerts.buttons["shop.example"])
    waitFor(app.alerts.buttons["other.example"])
    app.alerts.buttons["Cancel"].tap()
    waitForAbsence(app.alerts.firstMatch)
    XCTAssertFalse(element("picture.Wool socks").exists)

    reveal(element("picture.Cookbook")).tap()
    waitForBrowser(covering: element("picture.Cookbook"))
  }

  func testMoveWishFromEditorToNewList() {
    openChristmas()
    openList("Cookbook")
    scrollTo(element("editor.move"))
    tap("editor.move")
    type("Birthday", into: "move.newTitle")
    tap("move.create")
    expectToast(containing: "1 wish moved to “Birthday”")
    waitForAbsence(text("Cookbook"))
    app.navigationBars.buttons.element(boundBy: 0).tap()
    openList("Birthday")
    reveal(text("Cookbook"))
  }

  func testMoveWishBySwiping() {
    launch(scenario: "many", signedInAs: .ada)
    openChristmas()
    let row = app.cells.containing(.staticText, identifier: "Espresso cups").firstMatch
    let move = button("Move")
    for _ in 0..<3 where !move.exists {
      reveal(row).swipeRight()
      _ = move.waitForExistence(timeout: 3)
    }
    move.tap()
    tap("move.target.Big list")
    expectToast(containing: "1 wish moved to “Big list”")
    waitForAbsence(text("Espresso cups"))
  }

  func testMoveSeveralWishes() {
    launch(scenario: "many", signedInAs: .ada)
    openChristmas()
    reveal(element("owner.select")).tap()
    XCTAssertFalse(waitFor(app.buttons["select.move"].firstMatch).isEnabled)
    reveal(text("Cookbook")).tap()
    reveal(text("Wool socks")).tap()
    tap("select.move")
    tap("move.target.Big list")
    expectToast(containing: "2 wishes moved to “Big list”")
    waitForAbsence(text("Cookbook"))
    waitForAbsence(text("Wool socks"))
    reveal(text("Espresso cups"))
    waitFor(element("owner.addWish"))
  }

  func testEditListDetails() {
    openChristmas()
    tap("owner.more")
    button("Edit list details").tap()
    type("Xmas 2026", into: "editWishlist.title", replacing: true)
    tap("editWishlist.save")
    waitFor(text("Xmas 2026"))
  }

  func testMakeListPublicAndPrivateAgain() {
    openChristmas()
    let toggle = reveal(app.switches["owner.public"].firstMatch)
    waitFor(toggle, toHaveValue: "0")
    // The row is one element; only its trailing end is the switch itself.
    let control = toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5))
    control.tap()
    expectToast(containing: "is now public")
    waitFor(toggle, toHaveValue: "1")
    app.navigationBars.buttons.element(boundBy: 0).tap()
    waitFor(text("Public"))
  }

  func testPreviewAsGuestHidesPurchases() {
    openChristmas()
    tap("owner.preview")
    waitFor(text("Ada's wishlist"))
    waitFor(text("Preview: this is how others see your list. Purchases stay hidden from you."))
    XCTAssertFalse(element("buy.Cookbook").exists, "The owner preview only hints at the guests' button")
    XCTAssertFalse(text("Grandma").exists)
    tap("guest.exitPreview")
    waitFor(element("owner.shareURL"))
  }

  func testCopyLink() {
    openChristmas()
    tap("owner.copyLink")
    expectToast(containing: "Link copied")
  }

  func testRemoveFollower() {
    openChristmas()
    tap("owner.followers")
    waitFor(text("Bob"))
    tap("follower.remove.Bob")
    confirm("Remove follower")
    waitFor(text("Nobody follows this list yet."))
  }

  func testCreateNewShareLink() {
    openChristmas()
    tap("owner.more")
    button("Create a new share link").tap()
    tap("regenerate.confirm")
    expectToast(containing: "New link created")
    let url = waitFor(element("owner.shareURL"))
    XCTAssertFalse(url.label.contains(Self.christmasToken))
  }

  func testDeleteList() {
    openChristmas()
    tap("owner.more")
    button("Delete list").tap()
    confirm("Delete")
    waitFor(button("Create my first wishlist"))
    XCTAssertFalse(text("Christmas 2026").exists)
  }
}
