import json
import os
import re
import struct

STAGE = r'D:\Kimi工作区-重生\kimi-android-stage'
OUT_BASE = r'D:\Kimi工作区-重生\KimiCodeAndroid\app\src\main\jniLibs'
SYSTEM_LIBS = {'libc.so', 'libm.so', 'libdl.so', 'liblog.so'}


def norm(p):
    parts = []
    for x in p.replace('\\', '/').split('/'):
        if x in ('', '.'):
            continue
        if x == '..':
            if parts:
                parts.pop()
        else:
            parts.append(x)
    return '/'.join(parts)


def build_symlinks(root_dir):
    links = {}
    for root, _dirs, files in os.walk(root_dir):
        for f in files:
            if f.endswith('.symlink'):
                full = os.path.join(root, f)
                rel = norm(os.path.relpath(full, root_dir))[:-len('.symlink')]
                content = open(full).read().strip()
                dest = content if content.startswith('/') else (rel.rsplit('/', 1)[0] + '/' + content)
                links[rel] = norm(dest)
    return links


def resolve_lib(links, usr, root_dir, name):
    cand = norm('data/data/com.termux/files/usr/lib/' + name)
    seen = set()
    while cand in links and cand not in seen:
        seen.add(cand)
        cand = links[cand]
    p = os.path.join(root_dir, cand.replace('/', os.sep))
    if os.path.isfile(p):
        return p
    p2 = os.path.join(usr, 'lib', name)
    if os.path.isfile(p2):
        return p2
    return None


def parse_dynamic(path):
    data = open(path, 'rb').read()
    assert data[:4] == b'\x7fELF'
    e_phoff = struct.unpack_from('<Q', data, 32)[0]
    e_phentsize, e_phnum = struct.unpack_from('<HH', data, 54)
    segs = []
    dyn_off = dyn_size = None
    interp = None
    for i in range(e_phnum):
        off = e_phoff + i * e_phentsize
        p_type = struct.unpack_from('<I', data, off)[0]
        p_offset, p_vaddr, _pp, p_filesz, _ms, _al = struct.unpack_from('<QQQQQQ', data, off + 8)
        if p_type == 1:
            segs.append((p_vaddr, p_offset, p_filesz))
        elif p_type == 2:
            dyn_off, dyn_size = p_offset, p_filesz
        elif p_type == 3:
            interp = data[p_offset:p_offset + p_filesz].rstrip(b'\x00').decode()

    def v2o(vaddr):
        for va, o, sz in segs:
            if va <= vaddr < va + sz:
                return o + (vaddr - va)
        raise RuntimeError('bad vaddr ' + str(vaddr))

    strtab = strsz = soname = None
    needed = []
    for i in range(dyn_size // 16):
        tag, val = struct.unpack_from('<QQ', data, dyn_off + i * 16)
        if tag == 0:
            break
        if tag == 5:
            strtab = val
        elif tag == 10:
            strsz = val
        elif tag == 1:
            needed.append(val)
        elif tag == 14:
            soname = val
    so = v2o(strtab)

    def get_at(idx):
        end = data.index(b'\x00', so + idx)
        return data[so + idx:end].decode(), so + idx

    needed_info = [get_at(n) for n in needed]
    son_info = get_at(soname) if soname is not None else None
    return needed_info, son_info, interp


def make_new_name(orig, used):
    if orig.endswith('.so'):
        cand = orig
    else:
        m = re.match(r'^(lib.+?)\.so(?:\.(.+))?$', orig)
        cand = orig
        if m:
            stem, ver = m.group(1), m.group(2)
            compact = (stem + ver.split('.')[0] + '.so') if ver else (stem + '.so')
            c2 = stem + '.so'
            cand = compact if len(compact) <= len(orig) and len(compact) < len(c2) + 2 else c2
            if len(cand) > len(orig):
                cand = compact
        if len(cand) > len(orig):
            cand = orig[:-3] + 's.so'
    name = cand
    idx = 1
    while name in used and len(name) <= len(orig):
        stem = cand[:-3]
        suffix = str(idx) + '.so'
        max_stem = len(orig) - len(suffix)
        name = (stem[:max_stem] + suffix) if max_stem >= 3 else ('libx' + suffix)[:len(orig)]
        idx += 1
    return name


def patch_elf(src, dst, rename_map, self_soname_new=None):
    data = bytearray(open(src, 'rb').read())
    needed_info, son_info, _interp = parse_dynamic(src)
    for s, off in needed_info:
        ns = rename_map.get(s, s)
        assert len(ns) <= len(s), (s, ns)
        b = ns.encode('utf-8') + b'\x00'
        data[off:off + len(s) + 1] = b + b'\x00' * (len(s) - len(ns))
    if son_info is not None and self_soname_new is not None:
        s, off = son_info
        assert len(self_soname_new) <= len(s), ('soname', s, self_soname_new)
        ns = self_soname_new.encode('utf-8') + b'\x00'
        data[off:off + len(s) + 1] = ns + b'\x00' * (len(s) - len(self_soname_new))
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    with open(dst, 'wb') as f:
        f.write(data)
    nd2, _sn2, _i = parse_dynamic(dst)
    return [x[0] for x in nd2]


def process_abi(abi, root_dir):
    usr = os.path.join(root_dir, 'data', 'data', 'com.termux', 'files', 'usr')
    links = build_symlinks(root_dir)
    roots = [
        (os.path.join(usr, 'bin', 'node'), 'libnode_bin.so'),
        (os.path.join(usr, 'bin', 'bash'), 'libbash_bin.so'),
        (os.path.join(usr, 'bin', 'rg'), 'librg_bin.so'),
        (os.path.join(usr, 'bin', 'fd'), 'libfd_bin.so'),
        (os.path.join(usr, 'bin', 'git'), 'libgit_bin.so'),
    ]
    git_core = os.path.join(usr, 'libexec', 'git-core')
    extra_helpers = []
    hp = os.path.join(git_core, 'git-remote-http')
    if os.path.isfile(hp):
        extra_helpers.append((hp, 'libgit_remote_http.so'))

    libs_needed = {}
    queue = list(roots + extra_helpers)
    while queue:
        path, _ = queue.pop(0)
        needed_info, _s, interp = parse_dynamic(path)
        if interp and interp != '/system/bin/linker64':
            print('WARN interp for', path, interp)
        for n, _off in needed_info:
            if n in SYSTEM_LIBS or n.startswith('ld-'):
                continue
            rp = resolve_lib(links, usr, root_dir, n)
            if rp is None:
                raise RuntimeError('UNRESOLVED %s needed by %s' % (n, path))
            if n not in libs_needed:
                libs_needed[n] = rp
                queue.append((rp, None))

    used = set()
    orig_to_new = {}
    for orig in sorted(libs_needed.keys()):
        new = make_new_name(orig, used)
        used.add(new)
        orig_to_new[orig] = new

    out_jni = os.path.join(OUT_BASE, abi)
    os.makedirs(out_jni, exist_ok=True)
    for f in os.listdir(out_jni):
        os.remove(os.path.join(out_jni, f))

    needed_names = set(orig_to_new.values())
    for src, outname in roots + extra_helpers:
        nd = patch_elf(src, os.path.join(out_jni, outname), orig_to_new)
        for n in nd:
            assert n in SYSTEM_LIBS or n.startswith('ld-') or n in needed_names, ('unmapped', n)
    for orig, rp in sorted(libs_needed.items()):
        new = orig_to_new[orig]
        nd = patch_elf(rp, os.path.join(out_jni, new), orig_to_new, self_soname_new=new)
        for n in nd:
            assert n in SYSTEM_LIBS or n.startswith('ld-') or n in needed_names, ('lib unmapped', n)

    total = sum(os.path.getsize(os.path.join(out_jni, f)) for f in os.listdir(out_jni))
    print('[%s] %d files, %.1f MB total' % (abi, len(os.listdir(out_jni)), total / 1024 / 1024))
    for orig, new in sorted(orig_to_new.items()):
        print('  lib:', orig, '->', new)
    return orig_to_new


m_arm = process_abi('arm64-v8a', os.path.join(STAGE, 'extracted'))
m_x64 = process_abi('x86_64', os.path.join(STAGE, 'extracted-x64'))
assert m_arm == m_x64, 'arm64 and x64 lib name maps differ!'
with open(os.path.join(STAGE, 'jni_manifest.json'), 'w', encoding='utf-8') as f:
    json.dump({'origToNew': m_arm}, f, indent=2, ensure_ascii=False)
print('OK both ABIs consistent')
