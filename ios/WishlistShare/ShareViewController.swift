import SwiftUI
import UIKit

/// Entry point of the share extension ("Wishlist" in the share sheet). Uses the app's session through
/// the shared keychain group and the same API client, texts and editor as the app.
@objc(ShareViewController)
final class ShareViewController: UIViewController {
  override func viewDidLoad() {
    super.viewDidLoad()
    let l10n = L10n()
    let app = AppModel(l10n: l10n)
    let items = extensionContext?.inputItems.compactMap { $0 as? NSExtensionItem } ?? []
    let root = ShareView(model: ShareModel(app: app), items: items) { [weak self] in
      self?.extensionContext?.completeRequest(returningItems: nil)
    }
    .environment(app)
    .environment(l10n)
    .environment(\.locale, l10n.locale)

    let host = UIHostingController(rootView: root)
    addChild(host)
    host.view.frame = view.bounds
    host.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    view.addSubview(host.view)
    host.didMove(toParent: self)
  }
}
