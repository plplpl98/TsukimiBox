#!/bin/bash

if [ -z "${ANDROID_HOME:-}" ]; then
  if [ -d "$HOME/Android/Sdk" ]; then
    export ANDROID_HOME="$HOME/Android/Sdk"
  elif [ -d "$HOME/.local/lib/android/sdk" ]; then
    export ANDROID_HOME="$HOME/.local/lib/android/sdk"
  elif [ -d "$HOME/Library/Android/sdk" ]; then
    export ANDROID_HOME="$HOME/Library/Android/sdk"
  fi
fi

# NDK version is pinned for reproducible native builds; override with ANDROID_NDK_VERSION.
NDK_VERSION="${ANDROID_NDK_VERSION:-27.2.12479018}"

_NDK=""
for candidate in \
  "${ANDROID_NDK_HOME:-}" \
  "${NDK:-}" \
  "${ANDROID_HOME:-}/ndk/$NDK_VERSION" \
  "${ANDROID_HOME:-}/ndk-bundle"; do
  if [ -n "$candidate" ] && [ -f "$candidate/source.properties" ]; then
    _NDK="$candidate"
    break
  fi
done

if [ -z "$_NDK" ] && [ -d "${ANDROID_HOME:-}/ndk" ]; then
  _NDK=$(find "$ANDROID_HOME/ndk" -maxdepth 1 -mindepth 1 -type d -name "$NDK_VERSION" 2>/dev/null | head -n 1)
fi

if [ -z "$_NDK" ] || [ ! -f "$_NDK/source.properties" ]; then
  echo "Error: Android NDK $NDK_VERSION not found. Install it with sdkmanager or set ANDROID_NDK_HOME." >&2
  # 被 source 时 return 只退出本文件，不要把调用方的 shell 一起干掉
  return 1 2>/dev/null || exit 1
fi

export ANDROID_NDK_HOME=$_NDK
export NDK=$_NDK
