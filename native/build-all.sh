#!/bin/bash
# Builds the native core for every platform into native/prebuilt (needs cargo-zigbuild and zig).
set -e
cd "$(dirname "$0")"
cargo build --release
cp target/release/libthorium_native.so prebuilt/linux-x86_64/
for t in x86_64 aarch64; do
  MACOSX_DEPLOYMENT_TARGET=10.15 cargo zigbuild --release --target $t-apple-darwin
  cp target/$t-apple-darwin/release/libthorium_native.dylib prebuilt/macos-$t/
done
cargo zigbuild --release --target x86_64-pc-windows-gnu
cp target/x86_64-pc-windows-gnu/release/thorium_native.dll prebuilt/windows-x86_64/
