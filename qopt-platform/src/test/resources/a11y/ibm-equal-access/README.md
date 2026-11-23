# IBM Equal Access accessibility checker engine (test only)

- Package: `accessibility-checker-engine` 4.0.34 from the npm registry, file `ace.js` (browser build)
- Integrity of the package (npm `dist.integrity`, checked on download):
  `sha512-nGE7j5gI/914QLgt1tFcjM9kCr4EKx3HxctsZE8BobObYmQr+UoYsKdWVLowG4QHCB7G/F0Prr3kTwKENPHrcA==`
- License: Apache-2.0, Copyright IBM (see `ace.js.LICENSE.txt`); source https://github.com/IBMa/equal-access
- Used only by `AccessibilityTest` (issue #63): injected into pages rendered in Playwright's Chromium and run with
  the rule set `WCAG_2_2` (WCAG 2.2 A and AA). It is not part of the platform build or the shipped application.
- To update: download the new version, check its integrity against the npm registry, replace `ace.js` and the
  license file, and change the version above.
