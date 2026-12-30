// Renders frontend/public/icon.svg to the PNG icons a phone needs to put the app on its home screen.
// Run from the repository root after changing the SVG, with the e2e dependencies installed:
//   node tools/app-icon/render.mjs
import { readFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../../', import.meta.url));
const { chromium } = createRequire(`${root}e2e/package.json`)('@playwright/test');
const svg = await readFile(`${root}frontend/public/icon.svg`, 'utf8');

// The SVG fills its square edge to edge, so one drawing serves all three: Android crops the
// maskable ones, and iPhone rounds the corners of apple-touch-icon itself.
const sizes = { 'icon-192.png': 192, 'icon-512.png': 512, 'apple-touch-icon.png': 180 };

const browser = await chromium.launch();
for (const [name, size] of Object.entries(sizes)) {
  const page = await browser.newPage({ viewport: { width: size, height: size } });
  await page.setContent(
    `<style>html,body{margin:0}svg{display:block;width:${size}px;height:${size}px}</style>${svg}`,
  );
  await page.screenshot({ path: `${root}frontend/public/${name}`, omitBackground: false });
  await page.close();
}
await browser.close();
console.log('Wrote', Object.keys(sizes).join(', '));
