#!/bin/bash
# Creates the key all APKs are signed with and stores it as GitHub Actions secrets of this repository.
# Android only installs an update that is signed with the same key, so run this once and back up the folder.
set -euo pipefail
umask 077
dir="${1:-$HOME/.whateverwishlist-android}"
if [ -e "$dir/release.jks" ]; then
  echo "$dir/release.jks already exists; using it."
else
  mkdir -p "$dir"
  openssl rand -hex 24 | tr -d '\n' > "$dir/password.txt"
  keytool -genkeypair -keystore "$dir/release.jks" -storetype PKCS12 -storepass:file "$dir/password.txt" \
    -alias wishlist -keyalg RSA -keysize 4096 -validity 20000 -dname "CN=WhateverWishlist"
fi
base64 < "$dir/release.jks" | tr -d '\n' | gh secret set ANDROID_KEYSTORE_BASE64
gh secret set ANDROID_KEYSTORE_PASSWORD < "$dir/password.txt"
gh secret set ANDROID_KEY_PASSWORD < "$dir/password.txt"
printf wishlist | gh secret set ANDROID_KEY_ALIAS
echo "Done. Back up $dir – without it nobody can update the installed app."
