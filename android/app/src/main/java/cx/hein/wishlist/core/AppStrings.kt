package cx.hein.wishlist.core

/** Texts that only exist in the native apps; everything else comes from the generated [TKey]. */
enum class AppKey(val en: String, val de: String) {
  OpenLinkTitle("Open a shared wishlist", "Geteilte Wunschliste öffnen"),
  OpenLinkHint(
    "Paste the link someone sent you – or the whole message containing it.",
    "Füge den Link ein, den du bekommen hast – oder gleich die ganze Nachricht.",
  ),
  OpenLinkOpen("Open", "Öffnen"),
  OpenLinkInvalid("That doesn't look like a wishlist link.", "Das sieht nicht nach einem Wunschlisten-Link aus."),
  Paste("Paste", "Einfügen"),
  StatusApp("App version", "App-Version"),
  StatusWebApp("Open the web app", "Web-App öffnen"),
  Account("Account", "Konto"),
  EditWish("Edit", "Bearbeiten"),
  LanguageSettings("Change language in Settings", "Sprache in den Einstellungen ändern"),
  LinkSettings("Open wishlist links in this app", "Wunschlisten-Links in dieser App öffnen"),
  LinkSettingsHint(
    "Android asks for this once: allow the app to open supported links and select the address.",
    "Android verlangt das einmalig: Erlaube der App, unterstützte Links zu öffnen, und wähle die Adresse aus.",
  ),
  ShareSignedOut(
    "Log in to the Wishlist app first, then share the page again.",
    "Melde dich zuerst in der Wishlist-App an und teile die Seite dann noch einmal.",
  ),
  ShareNothing(
    "There's nothing to add here. Share a web page or a link.",
    "Hier gibt es nichts hinzuzufügen. Teile eine Webseite oder einen Link.",
  ),
  Less("Less", "Weniger"),
  More("More", "Mehr"),
}
