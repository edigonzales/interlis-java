'use strict';

const assert = require('node:assert/strict');
const {mkdirSync, writeFileSync} = require('node:fs');
const {join} = require('node:path');

const usage = 'Usage: node tools/verification/prepare-validator-area.cjs OUTPUT\n' +
  'Generate synthetic INTERLIS models and XTF files in a new directory and print fixture counts. No downloads.';
const output = process.argv[2];
if (process.argv.length === 3 && ['--help', '-h'].includes(output)) {
  console.log(usage);
  process.exit(0);
}
assert(output && !output.startsWith('-') && process.argv.length === 3, usage);
mkdirSync(output);

const issuer = 'https://example.org/validator-benchmark';
const columns = 40;
const rows = 32;

// Work in hundredths. Adjacent tiles reference the same edge in reverse order.
function edge(start, end, subdivisions, seed) {
  const horizontal = start[1] === end[1];
  const offsetAxis = horizontal ? 1 : 0;
  const segments = [];
  let from = start;
  for (let i = 1; i <= subdivisions; i++) {
    const to = start.map((ordinate, axis) => Math.round(ordinate + (end[axis] - ordinate) * i / subdivisions));
    if (i < subdivisions) to[offsetAxis] += (i * 13 + seed * 17) % 151 - 75;
    const middle = (i + seed) % 8 === 0
      ? from.map((ordinate, axis) => Math.round((ordinate + to[axis]) / 2)) : undefined;
    if (middle) middle[offsetAxis] += 24;
    segments.push({from, to, middle});
    from = to;
  }
  return segments;
}

function reverse(ring) {
  return ring.toReversed().map(({from, to, middle}) => ({from: to, to: from, middle}));
}

function rectangle(x1, y1, x2, y2, subdivisions, seed) {
  return [
    ...edge([x1, y1], [x2, y1], subdivisions, seed),
    ...edge([x2, y1], [x2, y2], subdivisions, seed + 1),
    ...reverse(edge([x1, y2], [x2, y2], subdivisions, seed + 2)),
    ...reverse(edge([x1, y1], [x1, y2], subdivisions, seed + 3))
  ];
}

function parcels() {
  const result = [];
  const x = index => 10000 * index + 235 * (index % 5);
  const y = index => 9000 * index + 140 * (index % 7);
  for (let row = 0; row < rows; row++) {
    for (let column = 0; column < columns; column++) {
      // Four separated groups, with uneven widths and heights inside each group.
      const shiftX = column < columns / 2 ? 0 : 180000;
      const shiftY = row < rows / 2 ? 0 : 220000;
      const x1 = x(column) + shiftX;
      const x2 = x(column + 1) + shiftX;
      const y1 = y(row) + shiftY;
      const y2 = y(row + 1) + shiftY;
      const horizontal = (y, level) => edge([x1, y], [x2, y], 20 + (column + 3 * level) % 7, column + level);
      const vertical = (x, level) => edge([x, y1], [x, y2], 20 + (row + 5 * level) % 7, row + level);
      const shell = [...horizontal(y1, row), ...vertical(x2, column + 1),
        ...reverse(horizontal(y2, row + 1)), ...reverse(vertical(x1, column))];
      const whereExcluded = row === 3 && column === 4;
      if (row % 6 === 2 && column % 6 === 2) {
        const island = rectangle(x1 + 1800, y1 + 1600, x1 + 5700, y1 + 5100, 4 + column % 3, row + column);
        result.push({faces: [[shell, reverse(island)]]}, {faces: [[island]]});
      } else {
        result.push({faces: [[shell]], whereExcluded});
      }
    }
  }
  return result;
}

function model(name, version, family, where, multi) {
  function shape(type) {
    return `${type} WITH (STRAIGHTS, ARCS) VERTEX Position WITHOUT OVERLAPS > 0.05`;
  }
  const selection = where ? '      active : MANDATORY BOOLEAN;\n' : '';
  const constraint = family === 'SURFACE'
    ? `      SET CONSTRAINT ${where ? 'WHERE active : ' : ''}INTERLIS.areAreasWithoutGaps(ALL, UNDEFINED, >>shape);\n` : '';
  return `INTERLIS 2.${version};
MODEL ${name} (en) AT "${issuer}" VERSION "1" =
  TOPIC Data =
    DOMAIN Position = COORD -10.00 .. 2900000.00, -10.00 .. 1400000.00, ROTATION 2 -> 1;
    CLASS Parcel =
      shape : MANDATORY ${shape(family)};
${selection}${constraint}    END Parcel;
${multi ? `    CLASS MultiParcel =\n      shape : MANDATORY ${shape('MULTIAREA')};\n    END MultiParcel;\n` : ''}  END Data;
END ${name}.
`;
}

function geometry(version) {
  const element = (name, value) => {
    const tag = version === 3 ? name.toUpperCase() : `g:${name}`;
    return `<${tag}>${value}</${tag}>`;
  };
  const coordinate = (prefix, point) => point.map((n, i) => element(`${prefix}${i + 1}`, (n / 100).toFixed(2))).join('');
  const ring = segments => element('polyline', element('coord', coordinate('c', segments[0].from)) +
    segments.map(({to, middle}) => middle ? element('arc', coordinate('c', to) + coordinate('a', middle))
      : element('coord', coordinate('c', to))).join(''));
  const surface = boundaries => element('surface', boundaries.map((segments, index) =>
    element(version === 3 ? 'boundary' : index === 0 ? 'exterior' : 'interior', ring(segments))).join(''));
  return (faces, multi) => multi ? element('multisurface', faces.map(surface).join('')) : surface(faces[0]);
}

function transfer(name, version, objects, where) {
  const writeGeometry = geometry(version);
  const lines = ['<?xml version="1.0" encoding="UTF-8"?>'];
  const topic = version === 3 ? `${name}.Data` : 'Data';
  if (version === 3) {
    lines.push('<TRANSFER xmlns="http://www.interlis.ch/INTERLIS2.3">',
      `<HEADERSECTION VERSION="2.3" SENDER="validator-benchmark"><MODELS><MODEL NAME="${name}" VERSION="1" URI="${issuer}"/></MODELS></HEADERSECTION>`,
      `<DATASECTION><${topic} BID="b">`);
  } else {
    lines.push(`<i:transfer xmlns="http://www.interlis.ch/xtf/2.4/${name}" xmlns:g="http://www.interlis.ch/geometry/1.0" xmlns:i="http://www.interlis.ch/xtf/2.4/INTERLIS">`,
      `<i:headersection><i:models><i:model>${name}</i:model></i:models><i:sender>validator-benchmark</i:sender></i:headersection>`,
      '<i:datasection><Data i:bid="b">');
  }
  objects.forEach(({faces, multi, whereExcluded}, index) => {
    const title = multi ? 'MultiParcel' : 'Parcel';
    const tag = version === 3 ? `${topic}.${title}` : title;
    const tid = version === 3 ? 'TID' : 'i:tid';
    const selection = where ? `<active>${!whereExcluded}</active>` : '';
    lines.push(`<${tag} ${tid}="p${index + 1}"><shape>${writeGeometry(faces, multi)}</shape>${selection}</${tag}>`);
  });
  lines.push(version === 3 ? `</${topic}></DATASECTION></TRANSFER>` : '</Data></i:datasection></i:transfer>');
  return lines.join('\n') + '\n';
}

function fixture(directory, name, version, family, objects, where = false, multi = false) {
  const path = join(output, directory);
  mkdirSync(join(path, 'models'), {recursive: true});
  writeFileSync(join(path, 'models', `${name}.ili`), model(name, version, family, where, multi));
  writeFileSync(join(path, 'data.xtf'), transfer(name, version, objects, where));
  const faces = objects.flatMap(object => object.faces);
  const rings = faces.flat();
  const segments = rings.flat();
  console.log([directory, objects.length, faces.length, rings.length, segments.length,
    segments.filter(segment => segment.middle).length, objects.filter(object => !where || !object.whereExcluded).length].join('\t'));
}

const tiles = parcels();
const multi = Array.from({length: 12}, (_, i) => ({multi: true, faces: [
  [rectangle(30000 * i, 700000, 30000 * i + 7500, 706000, 12, i)],
  [rectangle(30000 * i, 740000, 30000 * i + 6300, 746800, 8, i + 6)]
]}));

console.log('fixture\tobjects\tfaces\trings\tsegments\tarcs\tselected');
fixture('area-23', 'AreaBenchmark23', 3, 'AREA', tiles);
fixture('area-24', 'AreaBenchmark24', 4, 'AREA', [...tiles, ...multi], false, true);
fixture('without-gaps-24', 'WithoutGapsBenchmark24', 4, 'SURFACE', tiles);
fixture('without-gaps-missing', 'WithoutGapsMissing24', 4, 'SURFACE', tiles.filter(tile => !tile.whereExcluded));
fixture('without-gaps-where', 'WithoutGapsWhere24', 4, 'SURFACE', tiles, true);
