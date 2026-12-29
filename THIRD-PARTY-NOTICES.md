# Third-party notices

## ideas / comparison

- **infezoka/evodesk** (MIT License) — analyzed for design comparison; some
  techniques were reimplemented independently (SELinux `runcon u:r:shell:s0`
  launch, raw binder access to `input_policy`, capture scene 525). No source
  code from that project is copied.
  https://github.com/infezoka/evodesk

## bundled JavaScript in `app/assets/cover.js`

The prebuilt Frida agent bundle includes:
- **frida-java-bridge** 7.1.0 — LGPL-2.0 WITH WxWindows-exception-3.1
  (https://github.com/frida-packages/frida-java-bridge);
- **@frida/buffer**, **@frida/base64-js** — MIT; **@frida/ieee754** — BSD-3-Clause
  (bundled transitive dependencies of the agent build).
Source of our agent: `app/agent/cover.js`; rebuild command — in `docs/build.md`.

## build-time tooling (not distributed)

The build uses Android SDK build-tools (`aapt2`, `dx`, `zipalign`,
`apksigner`), JDK `javac`, `keytool` and `adb keygen`; they are not part of
this repository.
