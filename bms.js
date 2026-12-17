var fs = require('fs');
var path = require('path');
var common = require('./common');
var seatlayout = require('./seatlayout');

var fail = common.fail;
var fatalError = common.fatalError;

var STATUS_FILE_PATH = path.join(__dirname, 'status.json');

// Seat status codes that mean a seat is available to book.
var AVAILABLE_STATUS_CODES = ['1', '4', '7', '8'];

// Command-line options / config keys that hold a single value.
var OPTIONS = [
    { key: 'venueCode', flag: 'venue-code', type: 'string' },
    { key: 'sessionId', flag: 'session-id', type: 'string' },
    { key: 'ntfyTopic', flag: 'ntfy-topic', type: 'string' },
    { key: 'pollIntervalMs', flag: 'poll-interval-ms', type: 'int', min: 1 },
    { key: 'alertRepeat', flag: 'alert-repeat', type: 'int', min: 1 },
    { key: 'alertRepeatIntervalMs', flag: 'alert-repeat-interval-ms', type: 'int', min: 0 }
];

var HELP = [
    'bms - watch a BookMyShow show and send ntfy alerts when wanted seats open up.',
    '',
    'Usage: node bms.js --venue-code=<code> --session-id=<id> [options]',
    '',
    'Options:',
    '  --venue-code=<code>              BookMyShow venue code (required, e.g. ACKB)',
    '  --session-id=<id>                BookMyShow session id (required, e.g. 16660)',
    '  --seats=<spec>                   Seats to alert on: "ROWS:FROM-TO" entries separated by ";",',
    '                                   rows within an entry separated by ",".',
    '                                   e.g. "B:12-30;J:10-22;C,D,E:12-25"',
    '                                   Default: none set, so every available seat is alerted',
    '  --print-layout                   Print the seat map once and exit (no ntfy)',
    '  --poll-interval-ms=<ms>          Time between polls, >= 1 (default 60000)',
    '  --ntfy-topic=<topic>             ntfy topic to alert (required unless --print-layout)',
    '  --alert-repeat=<n>               Times each alert is sent, >= 1 (default 3)',
    '  --alert-repeat-interval-ms=<ms>  Gap between repeated alerts, >= 0 (default 10000)',
    '  --config=<path>                  JSON config file (see below)',
    '  -h, --help                       Show this help',
    '',
    'Environment variables:',
    '  NTFY_TOPIC                       ntfy topic (same as --ntfy-topic)',
    '  BMS_CLIENT_IP                    Sent as the true-client-ip / x-tp-client-id headers',
    '',
    'Config file keys (JSON object, all optional, unknown keys are rejected):',
    '  venueCode, sessionId, ntfyTopic, pollIntervalMs, alertRepeat, alertRepeatIntervalMs,',
    '  seats (object mapping row to [from, to], e.g. {"B": [12, 30], "C": [12, 25]})',
    '',
    'Precedence (later wins): built-in defaults < config file < env vars < command-line flags.',
    '',
    'Examples:',
    '  NTFY_TOPIC=my-secret-topic node bms.js --venue-code=ACKB --session-id=16660 --seats="B:12-30;C,D:12-25"',
    '  node bms.js --venue-code=ACKB --session-id=16660 --print-layout',
    '  node bms.js --config=config.json'
].join('\n');

function addSeatRange(seats, row, from, to, label) {
    if (row === '') {
        fail(label + ': empty row name');
    }
    if (seats[row]) {
        fail(label + ': row "' + row + '" is listed more than once');
    }
    if (!Number.isInteger(from) || !Number.isInteger(to) || from < 0 || from > to) {
        fail(label + ': row "' + row + '" needs a seat range with 0 <= from <= to, got ' + JSON.stringify([from, to]));
    }
    seats[row] = [from, to];
}

// "B:12-30;C,D:12-25" -> { B: [12, 30], C: [12, 25], D: [12, 25] }
function parseSeatsFlag(text) {
    var seats = Object.create(null);
    text.split(';').forEach(function (entry) {
        var match = entry.match(/^([^:]+):(\d+)-(\d+)$/);
        if (!match) {
            fail('--seats: bad entry "' + entry + '", expected ROWS:FROM-TO, e.g. "B:12-30;C,D:12-25"');
        }
        match[1].split(',').forEach(function (row) {
            addSeatRange(seats, row.trim(), Number(match[2]), Number(match[3]), '--seats');
        });
    });
    return seats;
}

function parseSeatsConfig(value) {
    if (value === null || typeof value !== 'object' || Array.isArray(value)) {
        fail('config "seats" must be an object mapping row to [from, to]');
    }
    var seats = Object.create(null);
    Object.keys(value).forEach(function (row) {
        var range = value[row];
        if (!Array.isArray(range) || range.length !== 2) {
            fail('config "seats": row "' + row + '" must be [from, to], got ' + JSON.stringify(range));
        }
        addSeatRange(seats, row, range[0], range[1], 'config "seats"');
    });
    return seats;
}

function loadSettings(argv) {
    var settings = common.loadSettings(argv, {
        help: HELP,
        options: OPTIONS,
        defaults: {
            pollIntervalMs: 60000,
            alertRepeat: 3,
            alertRepeatIntervalMs: 10000,
            seats: Object.create(null)
        },
        switches: ['print-layout'],
        extraFlags: ['seats'],
        extraConfigKeys: ['seats'],
        applyConfig: function (config, settings) {
            if (config.seats !== undefined) {
                settings.seats = parseSeatsConfig(config.seats);
            }
        },
        applyCli: function (cli, settings) {
            settings.printLayout = !!cli.switches['print-layout'];
            if (cli.flags.seats !== undefined) {
                settings.seats = parseSeatsFlag(cli.flags.seats);
            }
        }
    });

    if (!settings.venueCode || !settings.sessionId) {
        fail('--venue-code and --session-id are required (as flags or in the config file), see --help');
    }
    if (!settings.ntfyTopic && !settings.printLayout) {
        fail('Set NTFY_TOPIC env var, pass --ntfy-topic=<topic>, or set ntfyTopic in the config file (see --help)');
    }
    return settings;
}

var args = loadSettings(process.argv.slice(2));

var CLIENT_IP = process.env.BMS_CLIENT_IP;

// Seat keys ("<rowname><seatNumber>") already alerted on; cleared once a seat
// goes unavailable so it can re-trigger next time it opens up.
var alertedSeatKeys = new Set();

var headers = seatlayout.seatHeaders(CLIENT_IP);

var dataString = seatlayout.seatRequestBody(args.venueCode, args.sessionId);

function isSeatWanted(rowname, seatNumber) {
    var range = args.seats[rowname];
    if (Object.keys(args.seats).length === 0) {
        return true;
    }
    return range !== undefined && seatNumber >= range[0] && seatNumber <= range[1];
}

// One notification per poll for all newly available seats, so a big batch of
// seats opening at once doesn't hit ntfy's rate limit.
function alertSeatsAvailable(seatKeys) {
    var message = (seatKeys.length === 1 ? 'Seat ' : 'Seats ') + seatKeys.join(', ') + ' available!';
    common.alertBurst(args, message);
}

/*
 * One row block of the decrypted seat layout: "<rowcode>:<rowname>:<seat>:<seat>:...".
 *
 *   1:R:A101+01:A102+02:A103+03:A000+00:A206+05
 *
 *   rowcode  "1"   row identifier; purpose unknown (several rows can share one value)
 *   rowname  "R"   row label shown in the BookMyShow UI
 *   seat     "A206+05", i.e. <categoryLetter><statusCode><slotIndex>+<seatNumber>:
 *     categoryLetter  "A"   seating category, matches a letter in the legend (see
 *                           parseSeatLayout); rows are grouped by it, so the row's
 *                           categoryLetter is that of its first seat
 *     statusCode      "2"   availability; AVAILABLE_STATUS_CODES (1, 4, 7, 8) are
 *                           bookable, other values are taken/blocked/etc.
 *     slot digits     "06"  ignored: some halls count aisle gaps in them, others don't
 *     seatNumber      "05"  seat number shown in the UI; "00" (with status 0) is a gap
 *
 * PVR/INOX layouts use a second seat format without "+": "B101" is category B,
 * status 1, seat number 01 (gap: "B000"). Their spacer rows have an empty
 * rowcode and rowname and only gaps ("::A000:A000:..."); parseRows skips them.
 *
 * A third ("zone") format (AMB, some Cinepolis and single screens) puts a
 * 2-digit area code and an area-local column before "+": "A1013+1" is category
 * A, status 1, area 01, column 3, seat 1; its gaps are "A0+0" (no digits before
 * "+") and each row starts with an "A000" gap.
 *
 * In every format the gaps are explicit, so slotIndex is the seat's position in
 * the row (1-based), not the token's own digits.
 *
 * Returns { rowcode, rowname, categoryLetter, seats: [{ categoryLetter,
 * statusCode, slotIndex, seatNumber, available }] }.
 */
function parseRow(rowBlock) {
    var fields = rowBlock.split(':');
    if (fields.length < 3) {
        throw fatalError('malformed row "' + rowBlock + '"');
    }
    var seats = [];
    for (var i = 2; i < fields.length; i++) {
        var match = fields[i].match(/^([A-Za-z])(\d)(\d*)(?:\+(\d+))?$/);
        if (!match || (match[4] === undefined && match[3] === '')) {
            throw fatalError('malformed seat "' + fields[i] + '" in row "' + fields[1] + '"');
        }
        seats.push({
            categoryLetter: match[1],
            statusCode: match[2],
            slotIndex: String(i - 1),
            seatNumber: match[4] === undefined ? match[3] : match[4],
            available: AVAILABLE_STATUS_CODES.indexOf(match[2]) !== -1
        });
    }
    return {
        rowcode: fields[0],
        rowname: fields[1],
        categoryLetter: seats[0].categoryLetter,
        seats: seats
    };
}

// A spacer row (PVR/INOX) has an empty rowname and nothing but gaps.
function isSpacerRow(row) {
    return row.rowname === '' && row.seats.every(function (seat) {
        return parseInt(seat.seatNumber, 10) === 0;
    });
}

// Parses the row blocks and drops spacer rows; a nameless row with seats is fatal.
function parseRows(rowBlocks) {
    var rows = [];
    rowBlocks.forEach(function (rowBlock) {
        var row = parseRow(rowBlock);
        if (row.rowname === '' && !isSpacerRow(row)) {
            throw fatalError('row without a name has seats: "' + rowBlock + '"');
        }
        if (row.rowname !== '') {
            rows.push(row);
        }
    });
    return rows;
}

function processRow(row, seenSeatKeys, newSeatKeys, stats, categoryNames) {
    var categoryName = categoryNames[row.categoryLetter] || row.categoryLetter;

    row.seats.forEach(function (seat) {
        if (!seat.available) {
            return;
        }

        stats.totalAvailable++;
        stats.perRow[row.rowname] = (stats.perRow[row.rowname] || 0) + 1;
        stats.perCategory[categoryName] = (stats.perCategory[categoryName] || 0) + 1;

        var seatNumber = parseInt(seat.seatNumber, 10);
        if (!isSeatWanted(row.rowname, seatNumber)) {
            return;
        }

        var seatKey = row.rowname + seatNumber;
        seenSeatKeys.add(seatKey);
        stats.wantedSeats.push(seatKey);
        if (!alertedSeatKeys.has(seatKey)) {
            alertedSeatKeys.add(seatKey);
            newSeatKeys.push(seatKey);
        }
    });
}

function writeStatusFile(stats) {
    fs.writeFile(STATUS_FILE_PATH, JSON.stringify(stats, null, 2), function (err) {
        if (err) {
            console.error('status file write failed:', err.message);
        }
    });
}

function renderSeatLayoutRow(row) {
    var line = row.rowname.padEnd(2);

    row.seats.forEach(function (seat) {
        if (parseInt(seat.seatNumber, 10) === 0) {
            line += ' .. ';
            return;
        }
        line += ' ' + (seat.available ? '[' + seat.seatNumber + ']' : ' ' + seat.seatNumber + ' ');
    });
    console.log(line);
}

/*
 * Category legend entry: "<name>:<categoryLetter>:<code>:<n>:<flag>:<n>".
 *
 *   MAJESTIC:A:0000000002:1:N:0
 *
 *   name            "MAJESTIC"    category name shown to users
 *   categoryLetter  "A"           letter used by the seats of this category
 *   code            "0000000002"  unknown (zero-padded number, differs per category)
 *   n               "1"           unknown (1, 2, 3, ... across the legend)
 *   flag            "N"           unknown
 *   n               "0"           unknown
 *
 * Only name and categoryLetter are used.
 */
function parseCategoryNames(legend) {
    var names = {};
    legend.split('|').forEach(function (entry) {
        var fields = entry.split(':');
        if (fields.length < 2) {
            throw fatalError('malformed legend entry "' + entry + '"');
        }
        names[fields[1]] = fields[0];
    });
    return names;
}

/*
 * decrypted = "<category legend>||<row>|<row>|..." where "|" separates entries
 * and "||" separates the legend from the rows. Example (shortened):
 *
 *   MAJESTIC:A:0000000002:1:N:0|GRAND:B:0000000003:2:N:0||1:R:A101+01:A000+00:A206+05|2:M:B101+01:B406+06
 *
 * The part before "||" is the category legend, see parseCategoryNames; each
 * part after it is a row, see parseRow.
 */
function parseSeatLayout(decrypted) {
    var sections = decrypted.split('||');
    if (sections.length < 2) {
        throw fatalError('decrypted data has no "||" separator between legend and rows');
    }
    return {
        legend: sections[0],
        categoryNames: parseCategoryNames(sections[0]),
        rows: parseRows(sections[1].split('|').filter(function (rowBlock) {
            return rowBlock !== '';
        }))
    };
}

function printSeatLayout(layout) {
    console.log('=== Category legend ===');
    console.log(layout.legend);
    console.log('');
    console.log('=== Seat layout ([xx] = available, xx = booked, .. = no seat) ===');

    var currentCategory = null;
    layout.rows.forEach(function (row) {
        if (row.categoryLetter !== currentCategory) {
            if (currentCategory !== null) {
                console.log('');
            }
            console.log('--- ' + (layout.categoryNames[row.categoryLetter] || row.categoryLetter) + ' ---');
            currentCategory = row.categoryLetter;
        }
        renderSeatLayoutRow(row);
    });
}

// Returns the encrypted strData; any failure here is transient.
async function fetchEncryptedLayout() {
    var text = await common.fetchText(seatlayout.BMS_URL, {
        method: 'POST',
        headers: headers,
        body: dataString
    });

    var data;
    try {
        data = JSON.parse(text);
    } catch (err) {
        throw new Error('response is not JSON');
    }
    if (!data || !data.BookMyShow) {
        throw new Error('response has no BookMyShow key');
    }
    if (data.BookMyShow.blnSuccess === 'false') {
        throw new Error('BookMyShow reported failure: ' + (data.BookMyShow.strException || JSON.stringify(data)));
    }
    if (!data.BookMyShow.strData) {
        throw new Error('response has no strData');
    }
    return data.BookMyShow.strData;
}

function processSeatLayout(layout) {
    var stats = {
        timestamp: new Date().toISOString(),
        totalAvailable: 0,
        perRow: {},
        perCategory: {},
        wantedAvailable: 0,
        wantedSeats: []
    };

    var seenSeatKeys = new Set();
    var newSeatKeys = [];
    layout.rows.forEach(function (row) {
        processRow(row, seenSeatKeys, newSeatKeys, stats, layout.categoryNames);
    });
    if (newSeatKeys.length > 0) {
        alertSeatsAvailable(newSeatKeys);
    }
    stats.wantedAvailable = stats.wantedSeats.length;
    writeStatusFile(stats);

    // Drop keys for seats that are no longer available so they can re-alert later.
    alertedSeatKeys.forEach(function (seatKey) {
        if (!seenSeatKeys.has(seatKey)) {
            alertedSeatKeys.delete(seatKey);
        }
    });
}

common.runPoller('bms watcher', args, args.printLayout, async function () {
    var layout = parseSeatLayout(seatlayout.decrypt(await fetchEncryptedLayout()));
    if (args.printLayout) {
        printSeatLayout(layout);
    } else {
        processSeatLayout(layout);
    }
});
