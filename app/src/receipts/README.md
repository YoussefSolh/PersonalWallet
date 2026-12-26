# The files for reading printed receipts

`assets/receipts/latin.net` and `assets/receipts/arabic.net` are networks that read a line of print. They come from
[tessdata_fast](https://github.com/tesseract-ocr/tessdata_fast) of the Tesseract project, version 4.1.0, under the
Apache License 2.0 (`app/licenses/Apache-2.0.txt`). `scripts/make_receipt_networks.py` has taken them out of these originals
and changed nothing in them:

| File | Original | SHA-256 of the original | SHA-256 here |
|---|---|---|---|
| `latin.net` | `fra.traineddata` | `ced037562e8c80c13122dece28dd477d399af80911a28791a66a63ac1e3445ca` | `43388d126a789269c11d080d9ab23f65f2331d337111428b071e5a5495d53be5` |
| `arabic.net` | `script/Arabic.traineddata` | `47c262ac4e843c024df87ffa1363b77a821a843c069c71ef7650f4d2ecfea1e8` | `f73114e2e9d4356af03b672d819791d426b5fb1cbff46aac4d476b3776b922b5` |

They are in the app only with `app.readsPrintedReceipts=true` in `gradle.properties`.
