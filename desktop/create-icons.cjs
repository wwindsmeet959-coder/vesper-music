const fs = require("node:fs");
const path = require("node:path");
const zlib = require("node:zlib");

const side = 512;
const pixels = Buffer.alloc(side * side * 4);
const clamp = (value) => Math.max(0, Math.min(255, Math.round(value)));
const blend = (a, b, amount) => a + (b - a) * amount;

function roundedRectDistance(x, y, left, top, right, bottom, radius) {
  const qx = Math.abs(x - (left + right) / 2) - ((right - left) / 2 - radius);
  const qy = Math.abs(y - (top + bottom) / 2) - ((bottom - top) / 2 - radius);
  return Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - radius;
}

for (let y = 0; y < side; y++) {
  for (let x = 0; x < side; x++) {
    const i = (y * side + x) * 4;
    const nx = (x - side / 2) / side;
    const ny = (y - side / 2) / side;
    const glow = Math.max(0, 1 - Math.hypot(nx + 0.18, ny + 0.2) * 2.7);
    let r = blend(5, 43, glow);
    let g = blend(7, 28, glow);
    let b = blend(13, 78, glow);
    const dx = x - side / 2;
    const dy = y - side / 2;
    const ring = Math.abs(Math.hypot(dx, dy) - side * 0.34);
    const ringAlpha = Math.max(0, Math.min(0.35, (2.8 - ring) / 2.8));
    r = blend(r, 166, ringAlpha);
    g = blend(g, 209, ringAlpha);
    b = blend(b, 255, ringAlpha);
    const heights = [112, 190, 272, 222, 142];
    for (let bar = 0; bar < heights.length; bar++) {
      const centerX = 126 + bar * 66;
      const top = (side - heights[bar]) / 2;
      const distance = roundedRectDistance(x, y, centerX, top, centerX + 36, top + heights[bar], 18);
      if (distance <= 0) {
        const colors = [[205, 183, 255], [153, 200, 255], [106, 226, 255], [153, 200, 255], [226, 182, 255]][bar];
        const amount = Math.max(0, Math.min(1, 0.88 - Math.max(0, distance + 1) * 0.02));
        r = blend(r, colors[0], amount);
        g = blend(g, colors[1], amount);
        b = blend(b, colors[2], amount);
      }
    }
    pixels[i] = clamp(r);
    pixels[i + 1] = clamp(g);
    pixels[i + 2] = clamp(b);
    pixels[i + 3] = 255;
  }
}

const crcTable = Array.from({ length: 256 }, (_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
function crc32(buffer) {
  let crc = 0xffffffff;
  for (const byte of buffer) crc = crcTable[(crc ^ byte) & 0xff] ^ (crc >>> 8);
  return (crc ^ 0xffffffff) >>> 0;
}
function chunk(type, data) {
  const name = Buffer.from(type);
  const out = Buffer.alloc(12 + data.length);
  out.writeUInt32BE(data.length, 0);
  name.copy(out, 4);
  data.copy(out, 8);
  out.writeUInt32BE(crc32(Buffer.concat([name, data])), 8 + data.length);
  return out;
}
function encodePng(size = side, rgba = pixels) {
  const scanlines = Buffer.alloc(size * (size * 4 + 1));
  for (let y = 0; y < size; y++) {
    const row = y * (size * 4 + 1);
    scanlines[row] = 0;
    rgba.copy(scanlines, row + 1, y * size * 4, (y + 1) * size * 4);
  }
  const header = Buffer.alloc(13);
  header.writeUInt32BE(size, 0);
  header.writeUInt32BE(size, 4);
  header[8] = 8;
  header[9] = 6;
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk("IHDR", header),
    chunk("IDAT", zlib.deflateSync(scanlines)),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

const png = encodePng();
const output = path.join(__dirname, "resources");
fs.mkdirSync(output, { recursive: true });
fs.writeFileSync(path.join(output, "vesper.png"), png);
const iconHeader = Buffer.alloc(22);
iconHeader.writeUInt16LE(0, 0);
iconHeader.writeUInt16LE(1, 2);
iconHeader.writeUInt16LE(1, 4);
iconHeader.writeUInt8(0, 6);
iconHeader.writeUInt8(0, 7);
iconHeader.writeUInt8(0, 8);
iconHeader.writeUInt8(0, 9);
iconHeader.writeUInt16LE(1, 10);
iconHeader.writeUInt16LE(32, 12);
const icoSide = 256;
const icoPixels = Buffer.alloc(icoSide * icoSide * 4);
for (let y = 0; y < icoSide; y++) {
  for (let x = 0; x < icoSide; x++) {
    pixels.copy(icoPixels, (y * icoSide + x) * 4, ((y * 2) * side + x * 2) * 4, ((y * 2) * side + x * 2) * 4 + 4);
  }
}
const icoPng = encodePng(icoSide, icoPixels);
iconHeader.writeUInt32LE(icoPng.length, 14);
iconHeader.writeUInt32LE(22, 18);
fs.writeFileSync(path.join(output, "vesper.ico"), Buffer.concat([iconHeader, icoPng]));
