# Photo import: the real-photo test

Run on 30 December 2026 with `ocr/testset/run.py`: 14 photos of real cookbook pages, read by the app's own RapidOCR service. The photos themselves are not in git.

## Ingredient lines read exactly

Lines read exactly, out of the lines on the page, for each way of marking the photo. Then, for the most boxed reading: how many lines with a fraction were marked to check, whether the name came out right, how alike the method is to the page (1 is the same), and whether the app said the photo read badly.

| Photo | Whole photo | Ingredients box | Both boxes | Fractions marked | Name | Method | Read badly |
| --- | --- | --- | --- | --- | --- | --- | --- |
| IMG_7507.HEIC | 5/7 | 7/7 | 7/7 | 0/0 | 1. Starters E& light dishes | 1.0 | no |
| IMG_7508.HEIC | 10/10 | 10/10 | 10/10 | 0/0 | Smoked Venison withAsparagus and Goat's Cheese | 1.0 | no |
| IMG_7509.HEIC | 5/5 | 5/5 | 5/5 | 0/0 | Fish and seafood | 1.0 | no |
| IMG_7510.HEIC | 9/11 | 9/11 | 9/11 | 3/3 | right | 1.0 | no |
| IMG_7511.HEIC | 3/10 | 9/10 | 9/10 | 1/1 | right | 0.37 | no |
| IMG_7512.HEIC | 0/5 | 4/5 | 4/5 | 0/0 | Cheese Sauce | 0.24 | no |
| IMG_7513.HEIC | 0/10 | 10/10 | 10/10 | 0/0 | right | 0.62 | no |
| IMG_7514.HEIC | 0/6 | 6/6 | 6/6 | 1/1 | Sweet and Savoury Pancakes | 1.0 | no |
| IMG_7515.HEIC | 0/12 | 11/12 | – | 2/2 | right | 0.0 | no |
| IMG_7516.HEIC | 0/12 | 12/12 | – | 2/2 | right | 0.0 | no |
| IMG_7517.HEIC | 0/8 | 8/8 | 8/8 | 0/0 | right | 0.93 | no |
| IMG_7518.HEIC | 5/7 | 5/7 | 5/7 | 0/0 | right | 0.98 | no |
| IMG_7519.HEIC | 0/5 | 5/5 | 5/5 | 0/0 | right | 0.97 | no |
| IMG_7520.HEIC | 7/10 | 7/10 | 7/10 | 2/3 | right | 1.0 | no |

## Reader confidence and the cut-off

Each piece of text the reader found inside the boxes, by whether it matched the page exactly. A cut-off marks every line read with less confidence for checking.

| Cut-off | Wrong pieces caught | Right pieces marked anyway |
| --- | --- | --- |
| 0.5 | 0/54 | 0/308 |
| 0.6 | 2/54 | 0/308 |
| 0.7 | 2/54 | 0/308 |
| 0.75 | 2/54 | 0/308 |
| 0.8 | 2/54 | 0/308 |
| 0.85 | 2/54 | 0/308 |
| 0.9 | 4/54 | 1/308 |
| 0.95 | 12/54 | 6/308 |

## Misread lines

From the most boxed reading of each photo. Marked means it showed “Check this one”.

- IMG_7510.HEIC: “1/2 teaspoon salt” for “½ teaspoon salt”
- IMG_7510.HEIC: “juice 1½2 lemon” for “juice ½ lemon”
- IMG_7511.HEIC: “8 anchovy fllets in oil, drained” for “8 anchovy fillets in oil, drained” (not marked)
- IMG_7512.HEIC: “325 g (π1 oz) penne” for “325 g (11 oz) penne”
- IMG_7515.HEIC: “900g/2 lb chuck steak cut into 5cm/2"squares” for “900g/2 lb chuck steak cut into 5cm/2" squares” (not marked)
- IMG_7518.HEIC: “1 tablespoon. cornflour” for “1 tablespoon cornflour” (not marked)
- IMG_7518.HEIC: “25 8 (1 oz) margarine” for “25 g (1 oz) margarine”
- IMG_7520.HEIC: “1 quantity Rich Shortcrust Pastry (see page 136)” for “½ quantity Rich Shortcrust Pastry (see page 136)” (not marked)
- IMG_7520.HEIC: “100 g (32 oz) plain chocolate, broken into pieces” for “100 g (3½ oz) plain chocolate, broken into pieces”
- IMG_7520.HEIC: “100 g (32 oz) butter” for “100 g (3½ oz) butter”
- IMG_7520.HEIC: fraction line “½ quantity Rich Shortcrust Pastry (see page 136)” not marked (read as “1 quantity Rich Shortcrust Pastry (see page 136)”)
