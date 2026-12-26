#!/usr/bin/env node
// Measures what the event list's own script executes in a real browser.
//
//     node tools/coverage.mjs
//
// The page carries its data in the document and runs one inline script, so it is
// served at /kapan/ exactly as the site serves it, with the city pages under
// /kapan/<city>/. The harness loads the front page, checks that the list and the
// next-event card are filled, switches to the moviegoer audience, narrows the
// city, and then loads the Jakarta city page to check the same script renders a
// single-city view.
//
// Prints the ranges V8 executed per document, the inline script included. Exits
// non-zero when a check fails, so a run that breaks the page is red.
//
// Needs Node 22 or newer (the CDP client is the global WebSocket) and a
// Chrome/Chromium binary (CHROME_PATH overrides the search).

import { readFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import { dirname, extname, join, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
const { collect } = require('./v8-coverage.cjs');

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const SITE = join(ROOT, 'site');
const PREFIX = '/kapan/';
const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.ics': 'text/calendar; charset=utf-8',
  '.jpg': 'image/jpeg',
  '.png': 'image/png',
  '.svg': 'image/svg+xml',
};

const server = createServer(async (request, response) => {
  let path = normalize(decodeURIComponent(new URL(request.url, 'http://x').pathname));
  if (!path.startsWith(PREFIX)) {
    response.writeHead(404);
    response.end('not found');
    return;
  }
  path = path.slice(PREFIX.length - 1);
  if (path === '/' || path.endsWith('/')) path += 'index.html';
  const file = join(SITE, path);
  try {
    const body = await readFile(file);
    response.writeHead(200, { 'content-type': TYPES[extname(file)] || 'application/octet-stream' });
    response.end(body);
  } catch {
    response.writeHead(404);
    response.end('not found');
  }
});
await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
const base = `http://127.0.0.1:${server.address().port}${PREFIX}`;

const checks = [];
function check(name, ok, detail) {
  checks.push({ name, ok, detail });
}

async function evaluate(cdp, sessionId, expression) {
  const result = await cdp.send(
    'Runtime.evaluate',
    { expression, returnByValue: true, awaitPromise: true },
    sessionId
  );
  if (result.exceptionDetails) {
    throw new Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
  }
  return result.result.value;
}

const runs = [];
try {
  // One collect per document: V8 drops a document's inline-script coverage when
  // the page navigates away, so the city page is its own run rather than a
  // navigation inside the first one.
  runs.push(
    await collect({
      url: base,
      settleMs: 400,
      setup: async ({ cdp, sessionId }) => {
        const start = JSON.parse(
          await evaluate(
            cdp,
            sessionId,
            `JSON.stringify({
              cards: document.querySelectorAll("#list .ev").length,
              nextShown: getComputedStyle(document.getElementById("next")).display !== "none",
              next: document.getElementById("nexttitle").textContent,
              left: document.getElementById("nextleft").textContent,
              chips: [...document.querySelectorAll("#audchips .chip")].map((b) => [b.dataset.a, b.className]),
              cities: [...document.querySelectorAll("#chips .chip")].map((b) => b.dataset.c),
              meta: document.getElementById("meta").textContent.length,
            })`
          )
        );
        check('the front page lists events', start.cards > 0, JSON.stringify(start.cards));
        // The data file is regenerated between runs, so the card is either
        // counting down to something or hidden because nothing is upcoming.
        check(
          'the next-event card is hidden or filled in, never half-filled',
          start.nextShown ? start.next.length > 0 && start.left.length > 0 : start.next === '' && start.left === '',
          JSON.stringify([start.nextShown, start.next, start.left])
        );
        check(
          'both audiences are offered and developer is the default',
          start.chips.length === 2 && start.chips[0][0] === 'developers' && /\bon\b/.test(start.chips[0][1]),
          JSON.stringify(start.chips)
        );
        check('the city chips are there', start.cities.includes('all') && start.cities.length > 1, JSON.stringify(start.cities));
        check('the freshness footer is filled', start.meta > 0, String(start.meta));

        const movie = JSON.parse(
          await evaluate(
            cdp,
            sessionId,
            `(function () {
              const b = document.querySelector('#audchips .chip[data-a="moviegoers"]');
              b.click();
              return JSON.stringify({
                on: document.querySelector('#audchips .chip.on').dataset.a,
                cards: document.querySelectorAll("#list .ev").length,
                stored: localStorage.getItem("kapan_aud"),
                hash: location.hash,
                text: document.getElementById("list").textContent.slice(0, 200),
              });
            })()`
          )
        );
        check(
          'the moviegoer audience takes over and is remembered',
          movie.on === 'moviegoers' && movie.stored === 'moviegoers' && movie.hash === '#moviegoers',
          JSON.stringify([movie.on, movie.stored, movie.hash])
        );
        check('the list switches to films', movie.cards > 0 && /cinema|streaming|series/.test(movie.text), JSON.stringify(movie.cards));

        const city = JSON.parse(
          await evaluate(
            cdp,
            sessionId,
            `(function () {
              const before = document.querySelectorAll("#list .ev").length;
              const b = document.querySelector('#chips .chip[data-c="jakarta"]');
              b.click();
              return JSON.stringify({
                on: document.querySelector('#chips .chip.on').dataset.c,
                before,
                after: document.querySelectorAll("#list .ev").length,
              });
            })()`
          )
        );
        check(
          'a city chip narrows the list and marks itself chosen',
          city.on === 'jakarta' && city.after <= city.before && city.after > 0,
          JSON.stringify(city)
        );
      },
    })
  );

  runs.push(
    await collect({
      url: `${base}jakarta/`,
      settleMs: 400,
      setup: async ({ cdp, sessionId }) => {
        const jakarta = JSON.parse(
          await evaluate(
            cdp,
            sessionId,
            `JSON.stringify({
              title: document.title,
              cards: document.querySelectorAll("#list .ev").length,
              chips: document.querySelectorAll("#chips .chip").length,
            })`
          )
        );
        check(
          'the city page renders its own view',
          /developer events in jakarta/.test(jakarta.title) && jakarta.cards > 0 && jakarta.chips > 1,
          JSON.stringify(jakarta)
        );
      },
    })
  );
} finally {
  server.close();
}

for (const { name, ok, detail } of checks) {
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${ok ? '' : ' :: got ' + detail}`);
}

const totals = new Map();
for (const result of runs) {
  for (const entry of result.scripts) {
    if (!entry.url) continue;
    let covered = 0;
    let total = 0;
    for (const fn of entry.functions) {
      for (const range of fn.ranges) {
        total += 1;
        if (range.count > 0) covered += 1;
      }
    }
    const previous = totals.get(entry.url) || { covered: 0, total: 0 };
    totals.set(entry.url, { covered: previous.covered + covered, total: previous.total + total });
  }
}
const files = [...totals.entries()]
  .map(([url, counts]) => ({ url, ...counts }))
  .sort((a, b) => a.url.localeCompare(b.url));
const covered = files.reduce((n, f) => n + f.covered, 0);
const total = files.reduce((n, f) => n + f.total, 0);
console.log(`browser coverage (kapan): ${files.length} documents, ranges ${covered}/${total}`);
for (const f of files) console.log(`  ${new URL(f.url).pathname} ${f.covered}/${f.total}`);
for (const result of runs) for (const error of result.consoleErrors) console.error(`page error: ${error}`);

process.exit(checks.every((c) => c.ok) ? 0 : 1);
