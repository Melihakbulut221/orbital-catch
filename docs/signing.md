# Code signing policy

[Orbital Catch](../README.md) publishes Android builds from its public source. The repository owner, [@Melihakbulut221](https://github.com/Melihakbulut221), maintains the source, reviews changes from external contributors and approves releases and signing requests. Signing credentials are kept outside the repository. A pull request cannot publish or sign a release.

## Android 1.5.0

The APK and AAB in [release v1.5.0](https://github.com/Melihakbulut221/orbital-catch/releases/tag/v1.5.0) use the existing self-signed Android certificate. Its SHA-256 fingerprint is

```text
41:33:F3:87:F4:27:E3:F1:1B:7A:46:49:5C:16:95:CE:E2:1E:CB:94:61:45:2D:F2:AE:36:1D:F1:76:A0:0D:30
```

This fingerprint matches the 1.4.0 upload certificate. Google Play can use a different app signing key for delivery. A build downloaded here may not update a Play installation. Uninstalling may remove your local progress.

The AAB has a DigiCert timestamp. Stock JDK 17 reports exit code 4 with `jarsigner -verify -strict` because the publisher certificate is self-signed and its chain has no default Java trust anchor. The timestamp proves when the signature was made. No third-party signing service signed this release.

## Release process

The [Android workflow](../.github/workflows/android.yml) runs on a GitHub-hosted runner. It builds an unsigned AAB from the selected commit and runs Lint, simulation and JVM tests. The resulting artifact is for review. The release owner checks the source commit, artifact and test results before approving a signing request. Any future change in signing provider or certificate must be documented on the affected release. A separate signing identity requires a separate assessment of Android update compatibility.

## Privacy policy

The game does not require an account or include analytics or advertising services. The Android app requests no internet permission. It stores progress and settings locally. Android can back up or transfer the selected preferences with the user's system settings. The game excludes replay files from those backup rules. Sharing an invitation or a replay requires a user action. The user chooses the recipient, whose privacy policy applies to the shared content. macOS uses local preferences.

To remove the app, use the Android system uninstall command or delete the local Mac build. To remove Android progress, clear app storage before uninstalling. A system backup may restore preferences on a later installation.
