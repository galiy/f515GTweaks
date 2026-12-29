# Third-party notices

## ideas / comparison

- **infezoka/evodesk** (MIT License) — analyzed for design comparison; some
  techniques were reimplemented independently (SELinux `runcon u:r:shell:s0`
  launch, raw binder access to `input_policy`, capture scene 525). No source
  code from that project is copied.
  https://github.com/infezoka/evodesk

## build-time tooling (not distributed)

The build uses Android SDK build-tools (`aapt2`, `dx`, `zipalign`,
`apksigner`), JDK `javac`, `keytool` and `adb keygen`; they are not part of
this repository.
