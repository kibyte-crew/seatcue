// Captures raw BookMyShow responses as test fixtures for the SeatCue Android app.
//
// Usage: node tools/capture-fixtures.js --city=hyderabad --venue=ALUC [--movie="title words"] [--date=YYYYMMDD] [--session=<id>]
//
// Without --movie the first movie listed at the venue is used; without --date today is used (BookMyShow
// answers with the nearest open date); without --session the first session of that movie is used.
// Bodies are saved unchanged (no headers, no cookies). Also writes fixtures/README.md.
var fs = require('fs');
var path = require('path');
var CryptoJS = require('crypto-js');
var common = require('../common');
var bmsapi = require('../bmsapi');

var OUT_DIR = path.join(__dirname, '..', 'android', 'app', 'src', 'test', 'resources', 'fixtures');
var SEAT_URL = 'https://services-in.bookmyshow.com/doTrans.aspx';
var AES_KEY = CryptoJS.enc.Utf8.parse('kYp3s6v9y$B&E)H+MbQeThWmZq4t7w!z');
var AES_IV = CryptoJS.lib.WordArray.create(0, 128);
var MAX_LISTING_PROBES = 10;
var IMAGE_URL = /https?:\\?\/\\?\/[^"'\s\\]+\.(?:jpe?g|png|webp)|https?:\\?\/\\?\/assets-in\.bmscdn\.com[^"'\s\\]+/g;

var SEAT_HEADERS = {
    'accept': '*/*',
    'content-type': 'application/x-www-form-urlencoded',
    'origin': 'https://in.bookmyshow.com',
    'referer': 'https://in.bookmyshow.com/',
    'user-agent': 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/117.0.0.0 Safari/537.36',
    'x-app-code': 'WEB'
};

function parseArgs(argv) {
    var args = {};
    argv.forEach(function (arg) {
        var m = arg.match(/^--([a-z]+)=(.*)$/);
        if (!m) {
            throw new Error('bad argument: ' + arg);
        }
        args[m[1]] = m[2];
    });
    if (!args.city || !args.venue) {
        throw new Error('usage: node tools/capture-fixtures.js --city=<city> --venue=<code> [--movie="<title words>"] [--date=YYYYMMDD] [--session=<id>]');
    }
    return args;
}

function today() {
    return new Date().toISOString().slice(0, 10).replace(/-/g, '');
}

var manifest = [];
var notes = [];

// HTML pages embed the requester's IP and per-visit ids/tokens in their page state; blank those values.
var REDACTIONS = [
    /("(?:clientIp|trueClientIp|x-forwarded-for|cf-connecting-ip|true-client-ip|x-real-ip)":")[^"]*/gi,
    /(window\.clientIP = ')[^']*/g,
    /("bmsId":")[^"]*/g,
    /("freshchatAccessToken":")[^"]*/g,
    /("token":")[^"]*/g
];

function sanitize(body) {
    return REDACTIONS.reduce(function (text, re) { return text.replace(re, '$1REDACTED'); }, body);
}

function save(name, body, url, method) {
    if (/\.html$/.test(name)) {
        body = sanitize(body);
    }
    fs.writeFileSync(path.join(OUT_DIR, name), body);
    manifest.push({ name: name, url: url, method: method || 'GET', bytes: Buffer.byteLength(body) });
    console.log('saved ' + name + ' (' + Buffer.byteLength(body) + ' bytes)');
}

// GET url, retrying once with the fuller browser-like headers (as bmsapi does); returns the raw body.
async function getRaw(url, makeHeaders) {
    try {
        return await common.fetchText(url, { headers: makeHeaders(false) });
    } catch (err) {
        return await common.fetchText(url, { headers: makeHeaders(true) });
    }
}

function apiGetter(city) {
    return function (full) { return bmsapi.apiHeaders(city, full); };
}

function decrypt(b64) {
    return CryptoJS.AES.decrypt({ ciphertext: CryptoJS.enc.Base64.parse(b64) }, AES_KEY, {
        mode: CryptoJS.mode.CBC,
        iv: AES_IV
    }).toString(CryptoJS.enc.Utf8);
}

function imageUrls(text) {
    return Array.from(new Set(text.match(IMAGE_URL) || []));
}

async function probeListing(city, slug) {
    var base = bmsapi.BASE_URL;
    var candidates = [
        { path: '/api/explore/v1/discover/movies-' + slug, kind: 'api' },
        { path: '/api/explore/v1/discover/homepage', kind: 'api' },
        { path: '/api/explore/v1/discover/upcoming-movies-' + slug, kind: 'api' },
        { path: '/api/explore/v1/discover/coming-soon-' + slug, kind: 'api' },
        { path: '/api/explore/v1/discover/movies?regionCode=' + city.code, kind: 'api' },
        { path: '/api/v1/explore/movies/' + slug, kind: 'api' },
        { path: '/explore/movies-' + slug, kind: 'page' },
        { path: '/explore/upcoming-movies-' + slug, kind: 'page' }
    ].slice(0, MAX_LISTING_PROBES);
    var found = false;
    for (var i = 0; i < candidates.length; i++) {
        var c = candidates[i];
        var url = base + c.path;
        var line;
        try {
            // One request per candidate (no retry) so the probe budget is exact.
            var body = await common.fetchText(url, { headers: (c.kind === 'api' ? apiGetter(city) : bmsapi.pageHeaders)(false) });
            var images = imageUrls(body);
            var isJson = true;
            try { JSON.parse(body); } catch (err) { isJson = false; }
            line = 'HTTP 200, ' + body.length + ' bytes, ' + (isJson ? 'JSON' : 'HTML') + ', ' + images.length + ' image URL(s), ' +
                (body.match(/ET\d{8}/g) || []).length + ' event code(s)';
            if (c.kind === 'api' && isJson && images.length > 0 && !found) {
                save('listing-' + slug + '.json', body, url);
                found = true;
                line += ' -> SAVED as listing-' + slug + '.json';
            } else if (c.kind === 'page' && body.indexOf('"@type":"ItemList"') !== -1) {
                // The page is client-rendered, but its JSON-LD ItemList names the top movies with their ET codes.
                var pageName = c.path.split('/').pop() + '.html';
                save(pageName, body, url);
                line += ' -> SAVED as ' + pageName + ' (JSON-LD ItemList: movie names + ET codes + URLs; images are only site icons, no posters)';
            }
        } catch (err) {
            line = 'failed: ' + err.message;
        }
        console.log('probe ' + url + ': ' + line);
        notes.push('- `' + url + '`: ' + line);
        if (found) {
            break;
        }
    }
    return found;
}

function writeReadme(args, date, listingFound, extra) {
    var lines = [
        '# SeatCue test fixtures',
        '',
        'Raw BookMyShow response bodies captured by `tools/capture-fixtures.js` on ' + new Date().toISOString().slice(0, 10) + '.',
        'Bodies are saved unchanged (no cookies or response headers), except that HTML pages have the requester IP and per-visit ids/tokens (client IP fields, `bmsId`, `freshchatAccessToken`, `token` values) replaced with `REDACTED`.',
        '',
        'Command: `node tools/capture-fixtures.js ' + process.argv.slice(2).join(' ') + '`',
        '',
        '| File | Source | Bytes |',
        '| --- | --- | --- |'
    ];
    manifest.forEach(function (m) {
        lines.push('| `' + m.name + '` | ' + m.method + ' ' + m.url + ' | ' + m.bytes + ' |');
    });
    lines.push('', '## Listing and poster probing', '');
    lines.push(listingFound ? 'A listing endpoint returned JSON with image URLs (see the file above).' :
        'No JSON listing endpoint with movie cards and poster images was found (all `/api/...` candidates failed). ' +
        'The explore pages do work but are client-rendered: only their JSON-LD ItemList (movie name, ET code, URL, no images) is usable. ' +
        'Task 4 should use the search-only fallback for posters, and may read now-showing / coming-soon names from the explore pages.');
    lines.push('', 'Candidates tried (' + notes.length + ' requests):', '');
    notes.forEach(function (n) { lines.push(n); });
    lines.push('', '## Image URLs in the captured search / movie-day responses', '');
    extra.forEach(function (n) { lines.push('- ' + n); });
    lines.push('');
    fs.writeFileSync(path.join(OUT_DIR, 'README.md'), lines.join('\n'));
}

async function main() {
    var args = parseArgs(process.argv.slice(2));
    fs.mkdirSync(OUT_DIR, { recursive: true });
    var venue = args.venue.toUpperCase();
    var date = args.date || today();
    if (!common.isRealDate(date)) {
        throw new Error('--date must be a real date, YYYYMMDD');
    }
    var city = await bmsapi.resolveCity(args.city);
    var slug = city.slug;

    // City list and the city's cinemas page.
    var regionsUrl = bmsapi.BASE_URL + '/api/explore/v1/discover/regions';
    save('regions.json', await getRaw(regionsUrl, apiGetter({ code: 'HYD', slug: 'hyderabad' })), regionsUrl);
    var cinemasUrl = bmsapi.BASE_URL + '/' + slug + '/cinemas';
    save('cinemas-' + slug + '.html', await getRaw(cinemasUrl, bmsapi.pageHeaders), cinemasUrl);

    // Shows at the venue; BookMyShow answers with the nearest open date, which the other fixtures use.
    var day = await bmsapi.fetchVenueDay(venue, date);
    if (!day.date || day.shows.length === 0) {
        throw new Error('venue ' + venue + ' lists no shows around ' + date);
    }
    var byVenueUrl = bmsapi.BASE_URL + '/api/v3/mobile/showtimes/byvenue?dateCode=' + date + '&venueCode=' + encodeURIComponent(venue);
    var byVenueRaw = await getRaw(byVenueUrl, function (full) { return full ? bmsapi.apiHeaders({ code: 'HYD', slug: 'hyderabad' }, true) : {}; });
    save('byvenue-' + venue + '-' + date + '.json', byVenueRaw, byVenueUrl);
    var shows = day.shows;
    if (args.movie) {
        shows = shows.filter(function (s) { return bmsapi.containsWords(s.title, args.movie); });
        if (shows.length === 0) {
            throw new Error('venue ' + venue + ' has no show matching "' + args.movie + '" on ' + day.date);
        }
    }
    var title = shows[0].title;
    console.log('movie: ' + title + ', venue date: ' + day.date);

    // Movie search, per-day showtimes and movie page.
    var query = bmsapi.words(args.movie || title).join(' ');
    var querySlug = query.replace(/ /g, '-');
    var searchUrl = bmsapi.BASE_URL + '/api/v1/search/dynamic?q=' + encodeURIComponent(query) + '&instant=true&firstLoad=false';
    var searchRaw = await getRaw(searchUrl, apiGetter(city));
    save('search-' + slug + '-' + querySlug + '.json', searchRaw, searchUrl);
    var movies = await bmsapi.findMovies(city, args.movie || title);
    if (movies.length === 0) {
        throw new Error('search found no movie for "' + query + '"');
    }
    var et = movies[0].code;
    var movieDayUrl = bmsapi.BASE_URL + '/api/movies-data/v5/showtimes-by-event/primary-dynamic?etCodes=' + encodeURIComponent(et) +
        '&dateCode=' + day.date + '&isDesktop=true&regionCode=' + encodeURIComponent(city.code) +
        '&xLocationShared=false&memberId=&lsId=&subCode=&appCode=WEB&language=&refEventCode=';
    var movieDayRaw = await getRaw(movieDayUrl, apiGetter(city));
    save('movieday-' + slug + '-' + et + '-' + day.date + '.json', movieDayRaw, movieDayUrl);
    var pageUrl = bmsapi.BASE_URL + '/movies/' + slug + '/x/' + encodeURIComponent(et);
    var pageRaw = await getRaw(pageUrl, bmsapi.pageHeaders);
    save('movie-page-' + slug + '-' + et + '.html', pageRaw, pageUrl);

    // Seat layout (raw response and decrypted text).
    var session = args.session || shows[0].sessionId;
    var form = 'strCommand=GETSEATLAYOUT&strAppCode=WEB&strVenueCode=' + venue +
        '&lngTransactionIdentifier=0&strParam1=' + session +
        '&strParam2=WEB&strParam3=&strParam4=&strParam5=Y&strParam6=&strParam7=&strParam8=&strParam9=&strParam10=&strFormat=json';
    var seatRaw = await common.fetchText(SEAT_URL, { method: 'POST', headers: SEAT_HEADERS, body: form });
    var seatName = 'seatlayout-' + venue + '-' + session;
    save(seatName + '.json', seatRaw, SEAT_URL + ' (form: ' + form + ')', 'POST');
    var strData = JSON.parse(seatRaw).BookMyShow.strData;
    var decrypted = decrypt(strData);
    if (!decrypted) {
        throw new Error('seat layout decrypted to nothing');
    }
    save(seatName + '.decrypted.txt', decrypted, 'AES-CBC decryption of strData in ' + seatName + '.json (key/IV from bms.js)', 'derived');

    // Posters: probe listing endpoints and check what search / movie-day already carry.
    var listingFound = await probeListing(city, slug);
    var extra = [
        'search response: ' + imageUrls(searchRaw).length + ' image URL(s)' + (imageUrls(searchRaw)[0] ? ', e.g. ' + imageUrls(searchRaw)[0] : ''),
        'movie-day response: ' + imageUrls(movieDayRaw).length + ' image URL(s)' + (imageUrls(movieDayRaw)[0] ? ', e.g. ' + imageUrls(movieDayRaw)[0] : '')
    ];
    extra.forEach(function (e) { console.log(e); });
    writeReadme(args, day.date, listingFound, extra);
}

main().catch(function (err) {
    console.error('capture failed: ' + err.message);
    process.exitCode = 1;
});
