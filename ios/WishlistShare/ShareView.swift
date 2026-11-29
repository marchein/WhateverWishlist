import SwiftUI

/// "Add to wishlist" in the share sheet: a preview of what was found, the list to add to, and either
/// one tap to add it or the regular editor.
struct ShareView: View {
  @Environment(AppModel.self) private var app
  @Environment(L10n.self) private var l10n

  @State var model: ShareModel
  let items: [NSExtensionItem]
  let close: () -> Void

  @State private var editing = false
  @State private var savedInEditor = false

  var body: some View {
    NavigationStack {
      content
        .navigationTitle(l10n.t(.addTitle))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
          ToolbarItem(placement: .cancellationAction) {
            Button(l10n.t(.commonCancel), role: .cancel) { close() }
          }
        }
    }
    .task { await model.start(items: items) }
    .sheet(isPresented: $editing, onDismiss: editorClosed) {
      if let list = model.selected {
        ItemEditorView(wishlistID: list.id, item: nil, onChange: { savedInEditor = true }, prefill: model.prefill)
      }
    }
    .onChange(of: model.phase) { _, phase in
      guard case .added = phase else { return }
      Task {
        try? await Task.sleep(for: .seconds(1.2))
        close()
      }
    }
    .sensoryFeedback(.success, trigger: model.phase) { _, phase in
      if case .added = phase { return true }
      return false
    }
    .toastHost()
  }

  @ViewBuilder private var content: some View {
    switch model.phase {
    case .loading:
      ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
    case .signedOut:
      message(l10n.t(.shareSignedOut), systemImage: "person.crop.circle.badge.exclamationmark", color: .secondary)
    case .nothing:
      message(l10n.t(.shareNothing), systemImage: "link", color: .secondary)
    case .added(let list):
      message(l10n.t(.addAdded, ["title": list.title]), systemImage: "checkmark.circle.fill", color: .green)
    case .ready:
      form
    }
  }

  private func message(_ text: String, systemImage: String, color: Color) -> some View {
    VStack(spacing: 16) {
      Image(systemName: systemImage)
        .font(.system(size: 52))
        .foregroundStyle(color)
      Text(text)
        .font(.headline)
        .multilineTextAlignment(.center)
    }
    .padding(32)
    .frame(maxWidth: .infinity, maxHeight: .infinity)
  }

  private var form: some View {
    Form {
      Section { preview }
      if let lists = model.lists {
        if lists.isEmpty {
          Section { Text(l10n.t(.addNoLists)).foregroundStyle(.secondary) }
        } else {
          Section(l10n.t(.addList)) {
            Picker(l10n.t(.addList), selection: $model.selectedID) {
              ForEach(lists) { list in
                Text(list.title).tag(Optional(list.id))
              }
            }
            .pickerStyle(.inline)
            .labelsHidden()
          }
          Section {
            Button {
              Task { await model.add() }
            } label: {
              HStack {
                Spacer()
                if model.saving {
                  ProgressView()
                } else {
                  Label(l10n.t(.addAdd), systemImage: "plus").fontWeight(.semibold)
                }
                Spacer()
              }
            }
            .disabled(model.reading || model.saving || model.selected == nil || model.title.isEmpty)
            .accessibilityIdentifier("share.add")

            Button {
              savedInEditor = false
              editing = true
            } label: {
              HStack {
                Spacer()
                Label(l10n.t(.addEdit), systemImage: "square.and.pencil")
                Spacer()
              }
            }
            .disabled(model.reading || model.saving || model.selected == nil)
            .accessibilityIdentifier("share.edit")
          }
        }
      } else {
        Section {
          ProgressView().frame(maxWidth: .infinity)
        }
      }
    }
  }

  private var preview: some View {
    HStack(spacing: 14) {
      ZStack {
        if model.reading {
          ProgressView()
        } else {
          RemoteImage(url: app.config.assetURL(model.result?.image), contentMode: .fit, maxPointSize: ImageSize.editor)
        }
      }
      .frame(width: 72, height: 72)
      .background(Color(.secondarySystemBackground))
      .clipShape(.rect(cornerRadius: 12))

      VStack(alignment: .leading, spacing: 4) {
        if model.reading {
          Text(l10n.t(.addReading)).foregroundStyle(.secondary)
        } else {
          Text(model.title).font(.headline).lineLimit(3)
          if let price = model.result?.price {
            Text(l10n.formatPrice(price, currency: model.result?.currency))
              .font(.subheadline.weight(.semibold))
          }
          if let link = model.link, let host = URL(string: link)?.host() {
            Text(host).font(.caption).foregroundStyle(.secondary)
          }
          if model.result?.status == .failed {
            Text(l10n.t(.addNoDetails)).font(.caption).foregroundStyle(.secondary)
          }
        }
      }
      .frame(maxWidth: .infinity, alignment: .leading)
    }
    .padding(.vertical, 4)
  }

  private func editorClosed() {
    guard savedInEditor, let list = model.selected else { return }
    model.finish(in: list)
  }
}
