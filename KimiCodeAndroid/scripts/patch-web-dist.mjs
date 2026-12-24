import fs from 'node:fs';
import path from 'node:path';

const dir = 'D:/Kimi工作区-重生/kimi-code-official/apps/desktop/web-dist';

function splitTokens(value) {
  const out = [];
  let depth = 0;
  let quote = null;
  let cur = '';
  for (let i = 0; i < value.length; i++) {
    const ch = value[i];
    if (quote) {
      cur += ch;
      if (ch === '\\' && i + 1 < value.length) { cur += value[++i]; continue; }
      if (ch === quote) quote = null;
      continue;
    }
    if (ch === '"' || ch === "'") { quote = ch; cur += ch; continue; }
    if (ch === '(') depth++;
    if (ch === ')') depth = Math.max(0, depth - 1);
    if (/\s/.test(ch) && depth === 0) {
      if (cur) { out.push(cur); cur = ''; }
    } else {
      cur += ch;
    }
  }
  if (cur) out.push(cur);
  return out;
}

let insetCount = 0;
let maskCount = 0;

function processDecl(raw) {
  const trimmed = raw.trim();
  if (!trimmed || trimmed.startsWith('/*')) return raw;
  const colon = trimmed.indexOf(':');
  if (colon < 0) return raw;
  const prop = trimmed.slice(0, colon).trim();
  const val = trimmed.slice(colon + 1).trim();
  if (prop === 'inset' && val && !val.startsWith('var(')) {
    const important = val.endsWith('!important') ? '!important' : '';
    const v = important ? val.slice(0, -10).trim() : val;
    const p = splitTokens(v);
    if (p.length >= 1 && p.length <= 4) {
      const [a, b, c, d] = p;
      const right = b ?? a;
      const bottom = c ?? a;
      const left = d ?? b ?? a;
      insetCount++;
      const suffix = important ? ' !important' : '';
      return `top:${a}${suffix};right:${right}${suffix};bottom:${bottom}${suffix};left:${left}${suffix}`;
    }
  }
  if (/^mask-(image|position|repeat|size)$/.test(prop) && val) {
    maskCount++;
    return `-webkit-${prop}:${val};${prop}:${val}`;
  }
  return raw;
}

function transformCss(css) {
  let out = '';
  let bufStart = 0;
  let i = 0;
  let paren = 0;
  let quote = null;
  const n = css.length;
  while (i < n) {
    const ch = css[i];
    if (ch === '\\') { i += 2; continue; }
    if (quote) {
      if (ch === quote) quote = null;
      i++;
      continue;
    }
    if (ch === '"' || ch === "'") { quote = ch; i++; continue; }
    if (ch === '/' && css[i + 1] === '*') {
      const end = css.indexOf('*/', i + 2);
      i = end < 0 ? n : end + 2;
      continue;
    }
    if (ch === '(') { paren++; i++; continue; }
    if (ch === ')') { paren = Math.max(0, paren - 1); i++; continue; }
    if (paren === 0 && ch === '{') {
      out += css.slice(bufStart, i + 1);
      bufStart = i + 1;
    } else if (paren === 0 && ch === ';') {
      out += processDecl(css.slice(bufStart, i)) + ';';
      bufStart = i + 1;
    } else if (paren === 0 && ch === '}') {
      out += processDecl(css.slice(bufStart, i)) + '}';
      bufStart = i + 1;
    }
    i++;
  }
  out += css.slice(bufStart);
  return out;
}

let files = 0;
function walk(d) {
  for (const ent of fs.readdirSync(d, { withFileTypes: true })) {
    const full = path.join(d, ent.name);
    if (ent.isDirectory()) walk(full);
    else if (ent.name.endsWith('.css')) {
      const before = fs.readFileSync(full, 'utf8');
      insetCount = 0; maskCount = 0;
      const after = transformCss(before);
      fs.writeFileSync(full, after);
      files++;
      const openB = (after.match(/\{/g) || []).length;
      const closeB = (after.match(/\}/g) || []).length;
      if (openB !== closeB || (after.match(/"/g) || []).length % 2 !== 0) {
        throw new Error('Unbalanced CSS after transform in ' + full);
      }
      const remainingInset = (after.match(/(^|[;{])inset:/g) || []).length;
      console.log(`${path.basename(full)}: replaced ${insetCount} inset, ${maskCount} mask, remaining raw inset=${remainingInset}`);
    }
  }
}
walk(dir);
console.log('Done patching', files, 'CSS files');
