import SwiftUI

/// Someone's public wishlists, plus their private ones the viewer already follows.
struct ProfileView: View {
  @Environment(AppModel.self) private var model
  @Environment(L10n.self) private var l10n
  @Environment(Router.self) private var router
  let userID: String

  @State private var loaded: UserProfile?
  @State private var failed = false
  @State private var busy = false
  @State private var appeared = ContinuousClock.now

  /// What the start page already knew is there from the first frame, until the current state arrives.
  private var profile: UserProfile? { loaded ?? model.cachedProfile(id: userID) }
  private var name: String { profile?.displayName ?? model.ownerName(id: userID) ?? "" }

  var body: some View {
    Group {
      if profile == nil, failed {
        ContentUnavailableView(l10n.t(.profileNotFound), systemImage: "person.slash")
      } else {
        content
      }
    }
    .background(Color(.systemGroupedBackground))
    .navigationTitle(name)
    .navigationBarTitleDisplayMode(.inline)
    .task { await load() }
  }

  /// Without a profile yet, the name is already in its final place.
  private var content: some View {
    List {
      Section {
        header
          .frame(maxWidth: .infinity)
          .listRowBackground(Color.clear)
          .listRowInsets(EdgeInsets(top: 8, leading: 4, bottom: 8, trailing: 4))
      }
      if let profile {
        lists(profile)
      } else {
        ProgressView()
          .frame(maxWidth: .infinity)
          .listRowBackground(Color.clear)
      }
    }
    .refreshable { await load() }
    .softScrollEdges()
  }

  private func lists(_ profile: UserProfile) -> some View {
    Section {
      if profile.wishlists.isEmpty {
        Label(l10n.t(profile.isSelf ? .profileSelfEmpty : .profileEmpty, ["name": profile.displayName]), systemImage: "gift")
          .font(.subheadline)
          .foregroundStyle(.secondary)
      }
      ForEach(profile.wishlists) { wishlist in
        // Not a NavigationLink: when the profile was opened from this very list, SwiftUI finds the link's
        // value in the navigation path and keeps the row highlighted as if it were selected.
        Button {
          router.path.append(.wishlist(token: wishlist.shareToken))
        } label: {
          HStack {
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
            Spacer(minLength: 8)
            Image(systemName: "chevron.right")
              .font(.footnote.weight(.semibold))
              .foregroundStyle(.tertiary)
              .accessibilityHidden(true)
          }
          .contentShape(.rect)
        }
        .foregroundStyle(Color.primary)
      }
    } header: {
      Text(l10n.t(.profileLists))
    }
  }

  private var header: some View {
    VStack(spacing: 10) {
      Text(name.isEmpty ? " " : name.prefix(1).uppercased())
        .font(.largeTitle.bold())
        .foregroundStyle(.tint)
        .frame(width: 84, height: 84)
        .background(Color.accentColor.opacity(0.14), in: .circle)
        .accessibilityHidden(true)
      Text(name)
        .font(.title2.bold())
        .multilineTextAlignment(.center)
      if let profile { follow(profile) }
    }
  }

  @ViewBuilder
  private func follow(_ profile: UserProfile) -> some View {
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

  private func hint(_ profile: UserProfile) -> String {
    if profile.isSelf { return l10n.t(.profileSelfHint) }
    return l10n.t(profile.isFollowing ? .profileFollowingHint : .profileFollowHint, ["name": profile.displayName])
  }

  private func load() async {
    do {
      let fresh = try await model.api.getProfile(userID: userID)
      // Nothing moves while the screen is still sliding in; an unchanged profile isn't redrawn at all.
      if let shown = profile, shown.looksLike(fresh) {
        loaded = fresh
      } else {
        await PushTiming.waitForPushToFinish(since: appeared)
        withAnimation { loaded = fresh }
      }
      model.remember(fresh)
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
      var updated = profile ?? current
      updated.isFollowing = state.isFollowing
      withAnimation { loaded = updated }
      model.remember(updated)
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
