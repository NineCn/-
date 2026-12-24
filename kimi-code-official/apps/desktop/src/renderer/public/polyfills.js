(function () {
  if (typeof AbortSignal !== 'undefined' && typeof AbortSignal.prototype.throwIfAborted !== 'function') {
    AbortSignal.prototype.throwIfAborted = function () {
      if (this.aborted) {
        throw this.reason !== undefined ? this.reason : new Error('The operation was aborted');
      }
    };
  }
  if (typeof AbortController !== 'undefined' && typeof AbortSignal.prototype.abort !== 'function') {
    AbortSignal.prototype.abort = function (reason) {
      if (!this.aborted) {
        this.aborted = true;
        this.reason = reason;
        if (typeof Event === 'function') {
          var ev = new Event('abort');
          this.dispatchEvent(ev);
        }
      }
    };
  }
  if (typeof AbortSignal !== 'undefined' && typeof AbortSignal.any !== 'function') {
    AbortSignal.any = function (signals) {
      var ctrl = new AbortController();
      var list = Array.from(signals);
      list.forEach(function (sig) {
        if (sig.aborted) {
          if (typeof ctrl.abort === 'function' && AbortSignal.prototype.abort.toString().indexOf('[native code]') === -1) ctrl.abort(sig.reason);
          else ctrl.abort();
        }
      });
      if (ctrl.signal.aborted) return ctrl.signal;
      list.forEach(function (sig) {
        sig.addEventListener('abort', function onAbort() {
          list.forEach(function (s) { s.removeEventListener('abort', onAbort); });
          if (ctrl.signal.aborted) return;
          if (AbortSignal.prototype.abort.toString().indexOf('[native code]') === -1) ctrl.abort(sig.reason);
          else ctrl.abort();
        });
      });
      return ctrl.signal;
    };
  }
  if (typeof AbortSignal !== 'undefined' && typeof AbortSignal.timeout !== 'function') {
    AbortSignal.timeout = function (ms) {
      var ctrl = new AbortController();
      setTimeout(function () { ctrl.abort(new Error('TimeoutError')); }, ms);
      return ctrl.signal;
    };
  }
  if (!Object.hasOwn) {
    Object.hasOwn = function (obj, key) {
      return Object.prototype.hasOwnProperty.call(Object(obj), key);
    };
  }
  if (typeof Array.prototype.at !== 'function') {
    Array.prototype.at = function (n) {
      var len = this.length >>> 0;
      n = Math.trunc(n) || 0;
      if (n < 0) n += len;
      if (n < 0 || n >= len) return undefined;
      return this[n];
    };
  }
  if (typeof String.prototype.at !== 'function') {
    String.prototype.at = function (n) {
      var len = String(this).length;
      n = Math.trunc(n) || 0;
      if (n < 0) n += len;
      if (n < 0 || n >= len) return undefined;
      return String(this)[n];
    };
  }
  if (typeof Array.prototype.findLast !== 'function') {
    Array.prototype.findLast = function (fn, thisArg) {
      for (var i = this.length - 1; i >= 0; i--) {
        if (fn.call(thisArg, this[i], i, this)) return this[i];
      }
      return undefined;
    };
  }
  if (typeof Array.prototype.findLastIndex !== 'function') {
    Array.prototype.findLastIndex = function (fn, thisArg) {
      for (var i = this.length - 1; i >= 0; i--) {
        if (fn.call(thisArg, this[i], i, this)) return i;
      }
      return -1;
    };
  }
  if (typeof Array.prototype.toSorted !== 'function') {
    Array.prototype.toSorted = function (cmp) {
      return Array.from(this).sort(cmp);
    };
  }
  if (typeof Array.prototype.toReversed !== 'function') {
    Array.prototype.toReversed = function () {
      return Array.from(this).reverse();
    };
  }
  if (typeof Array.prototype.toSpliced !== 'function') {
    Array.prototype.toSpliced = function (start, deleteCount) {
      var arr = Array.from(this);
      var rest = Array.prototype.slice.call(arguments, 2);
      arr.splice.apply(arr, [start, deleteCount].concat(rest));
      return arr;
    };
  }
  if (typeof String.prototype.replaceAll !== 'function') {
    String.prototype.replaceAll = function (search, replace) {
      return this.split(search).join(replace);
    };
  }
  if (typeof Promise.any !== 'function') {
    Promise.any = function (iterable) {
      return new Promise(function (resolve, reject) {
        var errs = [];
        var list = Array.from(iterable);
        if (!list.length) return reject(new Error('All promises were rejected'));
        var left = list.length;
        list.forEach(function (p, i) {
          Promise.resolve(p).then(resolve, function (e) {
            errs[i] = e;
            left -= 1;
            if (left === 0) reject(new Error('All promises were rejected'));
          });
        });
      });
    };
  }
  if (typeof structuredClone !== 'function') {
    var clone = function (val, seen) {
      if (val === null || typeof val !== 'object') return val;
      if (seen.has(val)) return seen.get(val);
      if (val instanceof Date) return new Date(val.getTime());
      if (val instanceof RegExp) return new RegExp(val);
      if (val instanceof Map) {
        var m = new Map();
        seen.set(val, m);
        val.forEach(function (v, k) { m.set(clone(k, seen), clone(v, seen)); });
        return m;
      }
      if (val instanceof Set) {
        var s = new Set();
        seen.set(val, s);
        val.forEach(function (v) { s.add(clone(v, seen)); });
        return s;
      }
      if (val instanceof ArrayBuffer) return val.slice(0);
      if (ArrayBuffer.isView(val)) {
        return new val.constructor(val.buffer.slice(0), val.byteOffset, val.byteLength / val.BYTES_PER_ELEMENT);
      }
      var out = Array.isArray(val) ? [] : {};
      seen.set(val, out);
      Object.keys(val).forEach(function (k) { out[k] = clone(val[k], seen); });
      return out;
    };
    globalThis.structuredClone = function (val) { return clone(val, new Map()); };
  }
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID !== 'function' && typeof crypto.getRandomValues === 'function') {
    crypto.randomUUID = function () {
      var b = new Uint8Array(16);
      crypto.getRandomValues(b);
      b[6] = (b[6] & 0x0f) | 0x40;
      b[8] = (b[8] & 0x3f) | 0x80;
      var h = Array.from(b, function (x) { return x.toString(16).padStart(2, '0'); }).join('');
      return h.slice(0, 8) + '-' + h.slice(8, 12) + '-' + h.slice(12, 16) + '-' + h.slice(16, 20) + '-' + h.slice(20);
    };
  }
  if (typeof Intl !== 'undefined' && !Intl.Segmenter) {
    var segArr = function (arr) {
      return {
        [Symbol.iterator]: function () { return arr[Symbol.iterator](); },
        forEach: function (cb, t) { arr.forEach(cb, t); },
      };
    };
    Intl.Segmenter = function (locales, opts) {
      var gran = (opts && opts.granularity) || 'grapheme';
      this.resolvedOptions = function () { return { locale: typeof locales === 'string' ? locales : 'zh', granularity: gran }; };
      this.segment = function (input) {
        var s = String(input || '');
        var out = [];
        if (gran === 'grapheme') {
          var i = 0;
          while (i < s.length) {
            var code = s.codePointAt(i);
            var w = code > 0xffff ? 2 : 1;
            while (i + w < s.length && (s.charCodeAt(i + w) >= 0xfe00 && s.charCodeAt(i + w) <= 0xfe0f || s.charCodeAt(i + w) >= 0x0300 && s.charCodeAt(i + w) <= 0x036f)) w += 1;
            out.push({ segment: s.slice(i, i + w), index: i, input: s });
            i += w;
          }
        } else if (gran === 'word') {
          var re = /[\u4e00-\u9fff]|[a-zA-Z0-9_]+|\S/g;
          var m;
          while ((m = re.exec(s)) !== null) out.push({ segment: m[0], index: m.index, input: s, isWordLike: /[a-zA-Z0-9_\u4e00-\u9fff]/.test(m[0]) });
        } else {
          var re2 = /[^.!?。！？\n]+[.!?。！？\n]*|\n/g;
          var m2;
          while ((m2 = re2.exec(s)) !== null) out.push({ segment: m2[0], index: m2.index, input: s });
        }
        return segArr(out);
      };
    };
  }
  if (typeof Intl !== 'undefined' && !Intl.SupportedValuesOf) {
    Intl.SupportedValuesOf = function (key) { return key === 'calendar' ? ['gregory'] : ['en-US', 'zh-CN']; };
  }
  if (typeof Element !== 'undefined' && Element.prototype.scrollIntoViewIfNeeded === undefined) {
    Element.prototype.scrollIntoViewIfNeeded = function () { this.scrollIntoView(); };
  }
})();
