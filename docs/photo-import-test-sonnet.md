# Photo import: the real-photo test with Claude Sonnet

Run on 30 December 2026 with `tools/photo-testset/run.py`: 14 photos of real cookbook pages, read by Claude Sonnet through the app. The photos themselves are not in git. Milestone 10's RapidOCR results are in `docs/photo-import-test.md`; its numbers are in brackets here.

## Ingredient lines read exactly

Lines read exactly, out of the lines on the page, for each way of marking the photo. Then, for the most boxed reading: how many lines with a fraction were marked to check, how many wrong lines were marked, whether the name came out right, how alike the method is to the page (1 is the same; from the whole photo when only an ingredients box was drawn), whether the app said the photo read badly, and how long the read took.

| Photo | Whole photo | Ingredients box | Both boxes | Fractions marked | Wrong lines marked | Name | Method | Read badly | Seconds |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| IMG_7507.HEIC | 7/7 (5/7) | 7/7 (7/7) | 7/7 (7/7) | 0/0 | 0/0 | right | 1.0 | no | 2.9 |
| IMG_7508.HEIC | 10/10 (10/10) | 10/10 (10/10) | 10/10 (10/10) | 0/0 | 0/0 | right | 1.0 | no | 3.3 |
| IMG_7509.HEIC | 5/5 (5/5) | 5/5 (5/5) | 5/5 (5/5) | 0/0 | 0/0 | right | 1.0 | no | 2.5 |
| IMG_7510.HEIC | 11/11 (9/11) | 11/11 (9/11) | 11/11 (9/11) | 3/3 | 0/0 | right | 1.0 | no | 3.8 |
| IMG_7511.HEIC | 10/10 (3/10) | 10/10 (9/10) | 10/10 (9/10) | 1/1 | 0/0 | right | 1.0 | no | 3.4 |
| IMG_7512.HEIC | 5/5 (0/5) | 5/5 (4/5) | 5/5 (4/5) | 0/0 | 0/0 | right | 1.0 | no | 4.2 |
| IMG_7513.HEIC | 10/10 (0/10) | 10/10 (10/10) | 10/10 (10/10) | 0/0 | 0/0 | right | 1.0 | no | 4.1 |
| IMG_7514.HEIC | 6/6 (0/6) | 6/6 (6/6) | 6/6 (6/6) | 1/1 | 0/0 | right | 1.0 | no | 3.9 |
| IMG_7515.HEIC | 12/12 (0/12) | 12/12 (11/12) | – | 2/2 | 0/0 | right | 1.0 | no | 2.8 |
| IMG_7516.HEIC | 12/12 (0/12) | 12/12 (12/12) | – | 2/2 | 0/0 | right | 1.0 | no | 3.5 |
| IMG_7517.HEIC | 8/8 (0/8) | 8/8 (8/8) | 8/8 (8/8) | 0/0 | 0/0 | right | 1.0 | no | 5.1 |
| IMG_7518.HEIC | 7/7 (5/7) | 7/7 (5/7) | 7/7 (5/7) | 0/0 | 0/0 | right | 1.0 | no | 4.0 |
| IMG_7519.HEIC | 5/5 (0/5) | 5/5 (5/5) | 5/5 (5/5) | 0/0 | 0/0 | right | 0.97 | no | 2.9 |
| IMG_7520.HEIC | 10/10 (7/10) | 10/10 (7/10) | 10/10 (7/10) | 3/3 | 0/0 | right | 1.0 | no | 4.9 |

Across all photos: whole photo 118/118 (100%); ingredients box 118/118 (100%); both boxes 94/94 (100%).

## Misread lines

From the most boxed reading of each photo. Marked means it showed “Check this one”.

None.
