# Third-party notices

QuickSense is MIT licensed (see LICENSE). It uses the following work.

## Girish Kapale, kruti-dev-unicode-converter (MIT)
The Hindi legacy font converter (Kruti Dev and Walkman-Chanakya style fonts to Unicode) in `LegacyFontConverter.java` is a Java port and adaptation of work by Girish Kapale.
Source: https://github.com/girishkapale/kruti-dev-unicode-converter

    MIT License

    Copyright (c) 2026 Girish Kapale

    Permission is hereby granted, free of charge, to any person obtaining a copy
    of this software and associated documentation files (the "Software"), to deal
    in the Software without restriction, including without limitation the rights
    to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
    copies of the Software, and to permit persons to whom the Software is
    furnished to do so, subject to the following conditions:

    The above copyright notice and this permission notice shall be included in all
    copies or substantial portions of the Software.

    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
    FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
    AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
    LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
    OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
    SOFTWARE.

## Libraries (not copied into this repo, downloaded at build time)
- PDFBox-Android (com.tom-roush:pdfbox-android), Apache License 2.0. https://github.com/TomRoush/PdfBox-Android
- ZXing core (com.google.zxing:core), Apache License 2.0. https://github.com/zxing/zxing
- AndroidX libraries, Apache License 2.0. https://developer.android.com/jetpack/androidx
- Google ML Kit, text recognition (Devanagari) and image labeling, used under the ML Kit terms of service, not an open source license. https://developers.google.com/ml-kit/terms
  The models run on the phone. Image descriptions and OCR do not send pictures anywhere.

## jump3r 1.0.5 (LGPL 2.1 or later)
MP3 recording uses jump3r, a Java port of the LAME MP3 encoder (copyright The L.A.M.E. project and its contributors, and the jump3r authors; see the file headers in the source jar).
Project: https://github.com/Sciss/jump3r
The unmodified library is used. Matching source: `third_party/jump3r/jump3r-1.0.5-sources.jar`. Binary: `third_party/jump3r/jump3r-1.0.5.jar`. License: `third_party/jump3r/LICENSE-LGPL-2.1.txt` (also inside the app under About us, Open source licenses).

To replace jump3r with your own modified version (relinking): see `BUILDING.md`, section "Replacing jump3r".
