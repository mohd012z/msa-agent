"""Fail-closed ARM64 ELF and 16 KiB LOAD-segment checks; not a signature verifier."""
import struct
import sys
import zipfile


def check_elf(data):
    if len(data) < 64 or data[:7] != b'\x7fELF\x02\x01\x01':
        raise ValueError('not little-endian ELF64')
    hdr = struct.unpack_from('<16sHHIQQQIHHHHHH', data)
    if hdr[1:4] != (3, 183, 1):
        raise ValueError('expected AArch64 ET_DYN')
    off, size, count = hdr[5], hdr[9], hdr[10]
    if size != 56 or not 1 <= count <= 1024 or off < 64 or off + size * count > len(data):
        raise ValueError('invalid program header table')
    loads = 0
    for i in range(count):
        typ, flags, offset, addr, _, filesz, memsz, align = struct.unpack_from('<IIQQQQQQ', data, off + i * size)
        if typ != 1:
            continue
        loads += 1
        if align < 16384 or align & (align - 1) or (addr - offset) % align:
            raise ValueError('LOAD segment not 16 KiB compatible')
        if filesz > memsz or offset + filesz > len(data):
            raise ValueError('invalid LOAD bounds')
    if not loads:
        raise ValueError('no LOAD segments')
    return loads


def check_apk(path):
    with zipfile.ZipFile(path) as apk:
        names = apk.namelist()
        libs = [n for n in names if n.startswith('lib/') and n.endswith('.so')]
        if len(libs) != len(set(libs)):
            raise ValueError('duplicate native library entry')
        if 'lib/arm64-v8a/libmsa_native.so' not in libs:
            raise ValueError('missing MSA native engine')
        for name in libs:
            if len(name.split('/')) != 3 or not name.startswith('lib/arm64-v8a/'):
                raise ValueError('unexpected ABI')
            if apk.getinfo(name).file_size > 512 * 1024**2:
                raise ValueError('native library too large to verify')
            print(f'PASS {name}: {check_elf(apk.read(name))} LOAD segments')


if __name__ == '__main__':
    if len(sys.argv) != 2:
        sys.exit('usage: verify_native_apk.py APK')
    try:
        check_apk(sys.argv[1])
    except (ValueError, OSError, zipfile.BadZipFile, struct.error) as exc:
        sys.exit(f'FAIL: {exc}')
