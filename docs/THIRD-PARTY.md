# Third-party software in and around the oPhone mod jar

This lists what `mod/build/libs/ophone-<version>.jar` contains that the oPhone project did not write, and what
the phone downloads when the player asks, under which licence, and where the licence text is. It covers the
mod only (not the control server's Docker image, and not Minecraft, Fabric Loader or Fabric API, which the mod
needs but does not contain).

**Since 0.6.0 the mod jar no longer contains the WebRTC native libraries.** The jar (about 3 MB instead of 48)
carries only webrtc-java's Java API. The native library for the player's computer is downloaded by the player's
own game, from Maven Central (`repo1.maven.org`), when they tap "Download" under Calls in Settings. The build
writes each platform jar's size and SHA-256, and the SHA-256 of the native file inside it, into the mod jar
(`ophone-build.json`); the phone refuses anything else. The file is kept in
`<game folder>/ophone/lib/webrtc-<version>/` with the platform jar's licence files beside it under
`licenses/`. So the oPhone project no longer redistributes the native libraries: their publisher does. What
that changes for the questions at the end of this file has not been checked by anyone qualified. The licence
texts of all five platforms still travel in the mod jar, so a player can read them before downloading.

In the table below, the rows about native libraries describe what is **downloaded**, not what is in the jar.

**This is a list of facts, not legal advice. The section "Decisions the owner still has to make" at the end
names what has not been decided.**

## What is in the jar

| Component | What it is | Licence | Licence text in the jar |
|---|---|---|---|
| webrtc-java 1.0.2 (`dev.onvoid.webrtc:webrtc-java`) | The Java API to WebRTC that calls use; nested as `META-INF/jars/webrtc-java-1.0.2.jar` (this one is in the mod jar) | Apache License 2.0 | `META-INF/licenses/webrtc-java/LICENSE` and `NOTICE` |
| webrtc-java native libraries, one jar per platform on Maven Central, **downloaded on request, not in the mod jar** (Windows x64, Linux x64, Linux ARM64, macOS Intel, macOS Apple silicon) | One native library each (`webrtc-java-windows-x86_64.dll`, `libwebrtc-java-<os>-<arch>.so` / `.dylib`): webrtc-java's own native code with **libwebrtc linked into it statically** | Apache License 2.0 for webrtc-java's part; the rest as below | `META-INF/licenses/webrtc-natives/<platform>/NOTICE` |
| libwebrtc (the WebRTC project's library) | Audio and video engine, networking (ICE/TURN), encryption | BSD 3-Clause, plus the WebRTC additional patent grant | `META-INF/licenses/webrtc-natives/<platform>/webrtc/LICENSE.md` (first section) and `webrtc/PATENTS` |
| Third-party code built into libwebrtc | See the list below | Each under its own licence | The same `webrtc/LICENSE.md`, one section per component |
| NVIDIA Video Codec SDK header (Windows, Linux) | A header the native library was built with (hardware video encoding/decoding interfaces); no NVIDIA binary is included | MIT-style licence from NVIDIA | `META-INF/licenses/webrtc-natives/<platform>/nvenc/LICENSE`, and `nvdec/LICENSE` on Linux |
| libva headers (Linux) | Headers the Linux native library was built with (VA-API hardware video); no libva binary is included | MIT | `META-INF/licenses/webrtc-natives/<platform>/libva/COPYING` |
| Inter (the phone's UI font; `inter-regular.ttf`, `inter-semibold.ttf`) | The font all phone text is drawn in | SIL Open Font License 1.1 | `assets/ophone/font/inter_ofl.txt` |

The licence files of the platform jars differ between platforms, so each platform's are kept in its own
folder. They are copied out of the platform jars when the mod jar is built (`mod/build.gradle`, task `jar`),
never by hand, so they always match the bundled version. The nested jars also keep their own copies.

### Third-party code inside libwebrtc

As listed by the section headings of `webrtc/LICENSE.md` in the platform jars of webrtc-java 1.0.2 (the same
headings on all five platforms; the texts under them differ a little between Windows and the others): abseil-cpp, boringssl, compiler-rt, dav1d, ffmpeg, fft, fiat, g711,
g722, libaom, libc++, libjpeg_turbo, libsrtp, libvpx, libyuv, nasm, ooura, openh264, opus, perfetto, pffft,
protobuf, rnnoise, spl_sqrt_floor. Most are under BSD-style, MIT or Apache 2.0 licences. Three need to be
named separately:

- **FFmpeg** (Chromium's copy), under the **GNU Lesser General Public License, version 2.1 or later**.
  webrtc-java's NOTICE says it is linked into the native library **statically** and is there for H.264
  decoding. The LGPL sets conditions on distributing a library linked this way (among them: giving the
  licence text, saying the library is used, and making it possible for a recipient to relink against a
  changed FFmpeg, or offering what is needed to do so).
- **OpenH264** (Cisco), under the **BSD 2-Clause** licence, as source built into libwebrtc. This is not
  Cisco's prebuilt binary. **Open question for the owner, to settle before any public release:** whether
  Cisco's arrangement for H.264 patent royalties, which is offered for its own binary, has any bearing on a
  copy built from source, and whether H.264 patent licensing is needed at all for this distribution.
- **H.265/HEVC.** webrtc-java's NOTICE says the library decodes HEVC through the operating system's or the
  graphics card's hardware decoder only and contains no software HEVC encoder, and that whoever distributes
  it is responsible for the platform holding a licence for HEVC.

### What oPhone actually uses

- Audio: Opus. Video: **VP8 only** (libvpx). The mod restricts every call to VP8 and its repair formats
  (`RtcPeerLink.preferVp8`; a test checks that neither an offer nor an answer names H.264 or H.265), so the
  H.264 and H.265 code in the library is never used by oPhone. It is still **in** the file the jar ships.
- The separate `webrtc-java-media` jars (which carry a dynamically linked FFmpeg) are **not** used or bundled.

## Decisions the owner still has to make

Nobody has decided these yet; the build only makes sure the licence texts travel with the jar.

1. **Redistribution duties.** Publishing the mod jar (for example on a mod site) redistributes everything in
   the table. Whether shipping the licence texts as above is enough has not been checked by anyone qualified:
   in particular the **LGPL conditions for the statically linked FFmpeg**, and whether a notice shown to
   players (in the mod's description or in the game) is wanted.
2. **Video patents.** The jar contains H.264 code (OpenH264 as source, FFmpeg's decoder) and reaches hardware
   H.265 decoders, although oPhone never uses them. Whether distributing them unused matters, and whether a
   build of the native library without them is wanted instead, is an open decision. A library without them
   would have to be built from webrtc-java's sources; the project does not do that today.
3. **The mod's own licence** has not been chosen; nothing here states one.
4. **Mod sites' rules.** The jar no longer bundles native libraries, but it now **downloads executable code
   after installation**: the call library from Maven Central, and newer versions of itself from the oPhone
   server (Settings, "Software update"; signed, and only on the player's tap). Modrinth's and CurseForge's
   current rules on mods that download code or update themselves have not been checked against this. If a
   site does not allow self-updating, build the jars for that site with an empty `update_public_key`
   (gradle.properties), which leaves the update section out.

## When a dependency changes

Changing `webrtcVersion` in `mod/build.gradle` and `media/build.gradle` changes the bundled libraries and
their licence files together. After such a change, read the new `NOTICE` and the section headings of
`webrtc/LICENSE.md` again and bring this file up to date.
