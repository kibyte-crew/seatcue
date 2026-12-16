var CryptoJS = require('crypto-js');
var common = require('./common');

var fatalError = common.fatalError;

var AES_KEY = CryptoJS.enc.Utf8.parse('kYp3s6v9y$B&E)H+MbQeThWmZq4t7w!z');
var AES_IV = CryptoJS.lib.WordArray.create(0, 128);

var BMS_URL = 'https://services-in.bookmyshow.com/doTrans.aspx';

// Request headers; clientIp (optional) is sent as the true-client-ip / x-tp-client-id headers.
function seatHeaders(clientIp) {
    var headers = {
        'authority': 'services-in.bookmyshow.com',
        'accept': '*/*',
        'accept-language': 'en-IN,en-GB;q=0.9,en-US;q=0.8,en;q=0.7,es;q=0.6',
        'cache-control': 'no-store',
        'content-type': 'application/x-www-form-urlencoded',
        'origin': 'https://in.bookmyshow.com',
        'referer': 'https://in.bookmyshow.com/',
        'sec-ch-ua': '"Google Chrome";v="117", "Not;A=Brand";v="8", "Chromium";v="117"',
        'sec-ch-ua-mobile': '?0',
        'sec-ch-ua-platform': '"macOS"',
        'sec-fetch-dest': 'empty',
        'sec-fetch-mode': 'cors',
        'sec-fetch-site': 'same-site',
        'user-agent': 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/117.0.0.0 Safari/537.36',
        'x-app-code': 'WEB'
    };
    if (clientIp) {
        headers['true-client-ip'] = clientIp;
        headers['x-tp-client-id'] = clientIp;
    }
    return headers;
}

function seatRequestBody(venueCode, sessionId) {
    return 'strCommand=GETSEATLAYOUT&strAppCode=WEB&strVenueCode=' + venueCode
        + '&lngTransactionIdentifier=0&strParam1=' + sessionId
        + '&strParam2=WEB&strParam3=&strParam4=&strParam5=Y&strParam6=&strParam7=&strParam8=&strParam9=&strParam10=&strFormat=json';
}

function decrypt(base64CipherText) {
    var decrypted;
    try {
        var ciphertext = CryptoJS.enc.Base64.parse(base64CipherText);
        decrypted = CryptoJS.AES.decrypt({
            ciphertext: ciphertext
        }, AES_KEY, {
            mode: CryptoJS.mode.CBC,
            iv: AES_IV
        }).toString(CryptoJS.enc.Utf8);
    } catch (err) {
        throw fatalError('decrypt failed: ' + err.message);
    }
    if (decrypted === '') {
        throw fatalError('decrypt returned empty data');
    }
    return decrypted;
}

module.exports = {
    BMS_URL: BMS_URL,
    seatHeaders: seatHeaders,
    seatRequestBody: seatRequestBody,
    decrypt: decrypt
};
