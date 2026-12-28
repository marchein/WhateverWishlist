import SwiftUI

/// Someone's public wishlists, plus their private ones the viewer already follows.
struct ProfileView: View {
  @Environment(AppModel.self) private var model
  @Environment(L10n.self) private var l10n
  let userID: String

  @State private var profile: UserProfile?
  @State private var failed = false
  @State private var busy = false

  var body: some View {
    Group {
      if let profile {
        content(profile)
      } else if failed {
        ContentUnavailableView(l10n.t(.profileNotFound), systemImage: "person.slash")
      } else {
        ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
      }
    }
    .background(Color(.systemGroupedBackground))
    .navigationTitle(profile?.displayName ?? "")
    .navigationBarTitleDisplayMode(.inline)
    .task { await load() }
  }

  private func content(_ profile: UserProfile) -> some View {
    List {
      Section {
        header(profile)
          .frame(maxWidth: .infinity)
          .listRowBackground(Color.clear)
          .listRowInsets(EdgeInsets(top: 8, leading: 4, bottom: 8, trailing: 4))
      }
      Section {
        if profile.wishlists.isEmpty {
          Label(l10n.t(profile.isSelf ? .profileSelfEmpty : .profileEmpty, ["name": profile.displayName]), systemImage: "gift")
            .font(.subheadline)
            .foregroundStyle(.secondary)
        }
        ForEach(profile.wishlists) { wishlist in
          NavigationLink(value: Route.wishlist(token: wishlist.shareToken)) {
            WishlistRow(
              title: wishlist.title,
              subtitle: [
                l10n.t(.wishlistsWishCount, count: wishlist.itemCount ?? 0),
                l10n.formatDate(wishlist.eventDate),
              ],
              isPublic: wishlist.isPublic == true ? nil : false
            ) {
              Tile { Image(systemName: "gift.fill").font(.title3) }
            }
          }
        }
      } header: {
        Text(l10n.t(.profileLists))
      }
    }
    .refreshable { await load() }
    .softScrollEdges()
  }

  private func header(_ profile: UserProfile) -> some View {
    VStack(spacing: 10) {
      Text(profile.displayName.prefix(1).uppercased())
        .font(.largeTitle.bold())
        .foregroundStyle(.tint)
        .frame(width: 84, height: 84)
        .background(Color.accentColor.opacity(0.14), in: .circle)
        .accessibilityHidden(true)
      Text(profile.displayName)
        .font(.title2.bold())
        .multilineTextAlignment(.center)
      Text(hint(profile))
        .font(.subheadline)
        .foregroundStyle(.secondary)
        .multilineTextAlignment(.center)
      if !profile.isSelf {
        Button {
          Task { await toggleFollow() }
        } label: {
          Label(
            l10n.t(profile.isFollowing ? .sharedFollowing : .sharedFollow),
            systemImage: profile.isFollowing ? "checkmark" : "person.badge.plus"
          )
          .labelStyle(CompactLabelStyle())
          .font(.body.weight(.medium))
          .padding(.horizontal, 6)
        }
        .modifier(FollowButtonStyle(following: profile.isFollowing))
        .disabled(busy)
        .accessibilityIdentifier("profile.follow")
        .accessibilityAddTraits(profile.isFollowing ? .isSelected : [])
        .sensoryFeedback(.success, trigger: profile.isFollowing) { _, new in new }
        .padding(.top, 4)
      }
    }
  }

  private func hint(_ profile: UserProfile) -> String {
    if profile.isSelf { return l10n.t(.profileSelfHint) }
    return l10n.t(profile.isFollowing ? .profileFollowingHint : .profileFollowHint, ["name": profile.displayName])
  }

  private func load() async {
    do {
      profile = try await model.api.getProfile(userID: userID)
      failed = false
    } catch is CancellationError {
    } catch {
      failed = true
      model.show(error: error)
    }
  }

  private func toggleFollow() async {
    guard let current = profile, !current.isSelf, !busy else { return }
    busy = true
    defer { busy = false }
    do {
      let state =
        current.isFollowing
        ? try await model.api.unfollowUser(id: userID) : try await model.api.followUser(id: userID)
      withAnimation { profile?.isFollowing = state.isFollowing }
      model.show(
        success: l10n.t(state.isFollowing ? .profileFollowed : .profileUnfollowed, ["name": current.displayName]))
    } catch {
      model.show(error: error)
    }
  }
}

/// A wishlist (or person) in a list of links.
struct WishlistRow<Leading: View>: View {
  @Environment(L10n.self) private var l10n
  let title: String
  let subtitle: [String]
  /// Adds "Public" or "Private" when known.
  var isPublic: Bool?
  @ViewBuilder var tile: Leading

  var body: some View {
    HStack(spacing: 14) {
      tile
      VStack(alignment: .leading, spacing: 3) {
        Text(title).font(.headline).lineLimit(2)
        Text(subtitle.filter { !$0.isEmpty }.joined(separator: " · "))
          .font(.subheadline)
          .foregroundStyle(.secondary)
        if let isPublic {
          HStack(spacing: 4) {
            Image(systemName: isPublic ? "globe" : "lock.fill").imageScale(.small)
            Text(l10n.t(isPublic ? .visibilityPublic : .visibilityPrivate))
          }
          .font(.footnote)
          .foregroundStyle(.secondary)
        }
      }
    }
    .padding(.vertical, 4)
  }
}
