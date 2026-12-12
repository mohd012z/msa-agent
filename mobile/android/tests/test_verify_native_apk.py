import struct
import tempfile
import unittest
import zipfile
from pathlib import Path
from verify_native_apk import check_elf, check_apk


def elf(machine=183, align=16384, addr=0, filesz=120, count=1, typ=1):
    return struct.pack('<16sHHIQQQIHHHHHH', b'\x7fELF\x02\x01\x01', 3, machine, 1, 0, 64, 0, 0, 64, 56, count, 0, 0, 0) + struct.pack('<IIQQQQQQ', typ, 5, 0, addr, 0, filesz, 120, align)


class NativeGate(unittest.TestCase):
    def test_valid(self): self.assertEqual(check_elf(elf()), 1)
    def test_wrong_arch(self): self.assertRaises(ValueError, check_elf, elf(machine=62))
    def test_4k(self): self.assertRaises(ValueError, check_elf, elf(align=4096))
    def test_misaligned(self): self.assertRaises(ValueError, check_elf, elf(addr=4096))
    def test_truncated(self): self.assertRaises(ValueError, check_elf, elf()[:-1])
    def test_outside_file(self): self.assertRaises(ValueError, check_elf, elf(filesz=121))
    def test_no_load(self): self.assertRaises(ValueError, check_elf, elf(typ=2))
    def test_header_count(self): self.assertRaises(ValueError, check_elf, elf(count=2))
    def test_apk_all_libraries(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d)/'test.apk'
            with zipfile.ZipFile(path,'w') as z:
                z.writestr('lib/arm64-v8a/libmsa_native.so',elf())
                z.writestr('lib/arm64-v8a/libc++_shared.so',elf(align=4096))
            self.assertRaises(ValueError, check_apk,path)
    def test_apk_missing_engine(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d)/'test.apk'
            with zipfile.ZipFile(path,'w') as z:
                z.writestr('lib/arm64-v8a/other.so',elf())
            self.assertRaises(ValueError, check_apk,path)
    def test_apk_valid(self):
        with tempfile.TemporaryDirectory() as d:
            path=Path(d)/'test.apk'
            with zipfile.ZipFile(path,'w') as z:
                z.writestr('lib/arm64-v8a/libmsa_native.so',elf())
                z.writestr('lib/arm64-v8a/libc++_shared.so',elf())
            check_apk(path)

if __name__ == '__main__': unittest.main()
