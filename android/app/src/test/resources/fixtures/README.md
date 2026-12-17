# SeatCue test fixtures

Raw BookMyShow response bodies captured by `tools/capture-fixtures.js` on 2026-12-16.
Bodies are saved unchanged (no cookies or response headers), except that HTML pages have the requester IP and per-visit ids/tokens (client IP fields, `bmsId`, `freshchatAccessToken`, `token` values) replaced with `REDACTED`.

Command: `node tools/capture-fixtures.js --city=hyderabad --venue=ALUC`

| File | Source | Bytes |
| --- | --- | --- |
| `regions.json` | GET https://in.bookmyshow.com/api/explore/v1/discover/regions | 710089 |
| `cinemas-hyderabad.html` | GET https://in.bookmyshow.com/hyderabad/cinemas | 236342 |
| `byvenue-ALUC-20261216.json` | GET https://in.bookmyshow.com/api/v3/mobile/showtimes/byvenue?dateCode=20261216&venueCode=ALUC | 26162 |
| `search-hyderabad-idupu-kayitham.json` | GET https://in.bookmyshow.com/api/v1/search/dynamic?q=idupu%20kayitham&instant=true&firstLoad=false | 19187 |
| `movieday-hyderabad-ET00526528-20261216.json` | GET https://in.bookmyshow.com/api/movies-data/v5/showtimes-by-event/primary-dynamic?etCodes=ET00526528&dateCode=20261216&isDesktop=true&regionCode=HYD&xLocationShared=false&memberId=&lsId=&subCode=&appCode=WEB&language=&refEventCode= | 765615 |
| `movieday-hyderabad-ET00526528-20261217-single-edition.json` | GET https://in.bookmyshow.com/api/movies-data/v5/showtimes-by-event/primary-dynamic?etCodes=ET00526528&dateCode=20261217&isDesktop=true&regionCode=HYD&xLocationShared=false&memberId=&lsId=&subCode=&appCode=WEB&language=&refEventCode= (captured live 2026-12-17; one edition, so no `format-selector` sheet) | 502507 |
| `movie-page-hyderabad-ET00526528.html` | GET https://in.bookmyshow.com/movies/hyderabad/x/ET00526528 | 260584 |
| `seatlayout-ALUC-8083.json` | POST https://services-in.bookmyshow.com/doTrans.aspx (form: strCommand=GETSEATLAYOUT&strAppCode=WEB&strVenueCode=ALUC&lngTransactionIdentifier=0&strParam1=8083&strParam2=WEB&strParam3=&strParam4=&strParam5=Y&strParam6=&strParam7=&strParam8=&strParam9=&strParam10=&strFormat=json) | 8473 |
| `seatlayout-ALUC-8083.decrypted.txt` | derived AES-CBC decryption of strData in seatlayout-ALUC-8083.json (key/IV from bms.js) | 6268 |
| `seatlayout-PVHM-29308.json` | POST https://services-in.bookmyshow.com/doTrans.aspx (same form as above, strVenueCode=PVHM&strParam1=29308; second seat-layout format, PVR/INOX) | 3373 |
| `seatlayout-PVHM-29308.decrypted.txt` | derived AES-CBC decryption of strData in seatlayout-PVHM-29308.json | 2435 |
| `seatlayout-IGMH-90587.json` | POST https://services-in.bookmyshow.com/doTrans.aspx (same form as above, strVenueCode=IGMH&strParam1=90587; second seat-layout format, PVR/INOX) | 3909 |
| `seatlayout-IGMH-90587.decrypted.txt` | derived AES-CBC decryption of strData in seatlayout-IGMH-90587.json | 2839 |
| `seatlayout-AMBH-124032.decrypted.txt` | derived decrypted GETSEATLAYOUT layout: POST https://services-in.bookmyshow.com/doTrans.aspx (same form as above, strVenueCode=AMBH&strParam1=124032; third seat-layout format (zone), captured 2026-12-17) | 654 |
| `seatlayout-AMBH-123293.decrypted.txt` | derived decrypted GETSEATLAYOUT layout: POST https://services-in.bookmyshow.com/doTrans.aspx (same form as above, strVenueCode=AMBH&strParam1=123293; third seat-layout format (zone), captured 2026-12-17) | 3351 |
| `seatlayout-SRMO-27809.decrypted.txt` | derived decrypted GETSEATLAYOUT layout: POST https://services-in.bookmyshow.com/doTrans.aspx (same form as above, strVenueCode=SRMO&strParam1=27809; classic format whose own slot digits differ from the token position, captured 2026-12-17) | 10833 |
| `seatlayout-BRKH-12864.decrypted.txt` | derived decrypted GETSEATLAYOUT layout: POST https://services-in.bookmyshow.com/doTrans.aspx (same form as above, strVenueCode=BRKH&strParam1=12864; zone format, 4 areas that restart row letters, captured 2026-12-17) | 9314 |
| `seatlayout-SRCA-3045.decrypted.txt` | derived decrypted GETSEATLAYOUT layout: POST https://services-in.bookmyshow.com/doTrans.aspx (same form as above, strVenueCode=SRCA&strParam1=3045; classic format, areas that restart row letters, captured 2026-12-17) | 13884 |
| `seatlayout-CPHY-82466.decrypted.txt` | derived decrypted GETSEATLAYOUT layout: POST https://services-in.bookmyshow.com/doTrans.aspx (same form as above, strVenueCode=CPHY&strParam1=82466; zone format, one row mixes two classes with overlapping seat numbers, captured 2026-12-17) | 7959 |
| `seatlayout-CPMH-9894.decrypted.txt` | derived decrypted GETSEATLAYOUT layout: POST https://services-in.bookmyshow.com/doTrans.aspx (same form as above, strVenueCode=CPMH&strParam1=9894; third seat-layout format (zone), captured 2026-12-17) | 2734 |
| `movies-hyderabad.html` | GET https://in.bookmyshow.com/explore/movies-hyderabad | 109408 |
| `upcoming-movies-hyderabad.html` | GET https://in.bookmyshow.com/explore/upcoming-movies-hyderabad | 81980 |

## Listing and poster probing

No JSON listing endpoint with movie cards and poster images was found (all `/api/...` candidates failed). The explore pages do work but are client-rendered: only their JSON-LD ItemList (movie name, ET code, URL, no images) is usable. Task 4 should use the search-only fallback for posters, and may read now-showing / coming-soon names from the explore pages.

Candidates tried (8 requests):

- `https://in.bookmyshow.com/api/explore/v1/discover/movies-hyderabad`: failed: HTTP 500
- `https://in.bookmyshow.com/api/explore/v1/discover/homepage`: failed: HTTP 500
- `https://in.bookmyshow.com/api/explore/v1/discover/upcoming-movies-hyderabad`: failed: HTTP 500
- `https://in.bookmyshow.com/api/explore/v1/discover/coming-soon-hyderabad`: failed: HTTP 500
- `https://in.bookmyshow.com/api/explore/v1/discover/movies?regionCode=HYD`: failed: HTTP 500
- `https://in.bookmyshow.com/api/v1/explore/movies/hyderabad`: failed: HTTP 404
- `https://in.bookmyshow.com/explore/movies-hyderabad`: HTTP 200, 109495 bytes, HTML, 11 image URL(s), 44 event code(s) -> SAVED as movies-hyderabad.html (JSON-LD ItemList: movie names + ET codes + URLs; images are only site icons, no posters)
- `https://in.bookmyshow.com/explore/upcoming-movies-hyderabad`: HTTP 200, 82098 bytes, HTML, 11 image URL(s), 26 event code(s) -> SAVED as upcoming-movies-hyderabad.html (JSON-LD ItemList: movie names + ET codes + URLs; images are only site icons, no posters)

## Image URLs in the captured search / movie-day responses

- search response: 9 image URL(s), e.g. https://assets-in.bmscdn.com/discovery-catalog/collections/left-chevron-collection-202511131232.png
- movie-day response: 34 image URL(s), e.g. https://assets-in.bmscdn.com/moviesmaster/movies-showtimes/v4/common/left-chevron.png
