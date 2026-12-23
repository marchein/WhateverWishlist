import SwiftUI

/// Lets the owner choose the list wishes are moved to; a new list can be created on the spot.
struct MoveTargetSheet: View {
  @Environment(AppModel.self) private var model
  @Environment(L10n.self) private var l10n
  @Environment(\.dismiss) private var dismiss
  /// The list the wishes are on now; it isn't offered.
  let sourceID: String
  let count: Int
  let onChoose: (Wishlist) -> Void

  /// nil while loading.
  @State private var lists: [Wishlist]?
  @State private var newTitle = ""
  @State private var creating = false

  var body: some View {
    NavigationStack {
      List {
        if let lists {
          Section {
            if lists.isEmpty {
              Text(l10n.t(.moveEmpty)).foregroundStyle(.secondary)
            }
            ForEach(lists) { list in
              Button {
                choose(list)
              } label: {
                VStack(alignment: .leading, spacing: 2) {
                  Text(list.title).font(.headline)
                  Text(subtitle(list)).font(.subheadline).foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(.rect)
              }
              .foregroundStyle(.primary)
              .accessibilityIdentifier("move.target.\(list.title)")
            }
          } footer: {
            Text(l10n.t(.moveHint))
          }
          Section(l10n.t(.wishlistsNew)) {
            HStack {
              TextField(l10n.t(.moveNewPlaceholder), text: $newTitle)
                .submitLabel(.done)
                .onSubmit { Task { await create() } }
                .onChange(of: newTitle) { _, value in
                  if value.count > 120 { newTitle = String(value.prefix(120)) }
                }
                .accessibilityIdentifier("move.newTitle")
              Button(l10n.t(.wishlistsCreate)) { Task { await create() } }
                .buttonStyle(.borderless)
                .disabled(newTitle.trimmed.isEmpty)
                .accessibilityIdentifier("move.create")
            }
          }
        } else {
          ProgressView().frame(maxWidth: .infinity)
        }
      }
      .disabled(creating)
      .navigationTitle(l10n.t(.moveHeader, count: count))
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .cancellationAction) {
          Button(l10n.t(.commonCancel), role: .cancel) { dismiss() }.disabled(creating)
        }
      }
      .task { await load() }
    }
    .presentationDetents([.medium, .large])
    .opaqueSheetBackground()
    .interactiveDismissDisabled(creating)
    .toastHost()
  }

  private func subtitle(_ list: Wishlist) -> String {
    let wishes = l10n.t(.wishlistsWishCount, count: list.itemCount ?? 0)
    return list.eventDate == nil ? wishes : "\(wishes) · \(l10n.formatDate(list.eventDate))"
  }

  private func choose(_ list: Wishlist) {
    dismiss()
    onChoose(list)
  }

  private func load() async {
    do {
      lists = try await model.api.listWishlists().filter { $0.id != sourceID }
    } catch is CancellationError {
    } catch {
      model.show(error: error)
      dismiss()
    }
  }

  private func create() async {
    let title = newTitle.trimmed
    guard !title.isEmpty, !creating else { return }
    creating = true
    defer { creating = false }
    do {
      choose(try await model.api.createWishlist(WishlistInput(title: title, description: nil, eventDate: nil)))
    } catch {
      model.show(error: error)
    }
  }
}
