"""Verify the actual PE resource tree and launch trailer in both exported Windows archives."""
from pathlib import Path
from zipfile import ZipFile
from struct import unpack_from
import sys
for path in Path(sys.argv[1]).glob('*.zip'):
    with ZipFile(path) as z:
        b=z.read("OpenSite.exe"); icon=z.read("Site.ico")[22:]
    u16=lambda at: unpack_from("<H",b,at)[0]
    u32=lambda at: unpack_from("<I",b,at)[0]
    pe=u32(0x3c); assert b[pe:pe+4]==b'PE\0\0' and u16(pe+4)==0x8664
    opt=pe+24; sec=opt+u16(pe+20); rva=u32(opt+128)
    dirs=[sec+40*i for i in range(u16(pe+6))]
    rs=next(p for p in dirs if b[p:p+5]==b'.rsrc')
    raw=u32(rs+20); assert u32(rs+12)==rva
    def entry(d,tag):
        for i in range(u16(raw+d+12)+u16(raw+d+14)):
            p=raw+d+16+i*8
            if u32(p)==tag:return u32(p+4)&0x7fffffff
        raise AssertionError(tag)
    def data(kind):
        leaf=raw+entry(entry(entry(0,kind),1),0x409)
        p=raw+u32(leaf)-rva
        return b[p:p+u32(leaf+4)]
    assert data(3)==icon and data(14)[2:6]==b'\1\0\1\0'
    assert b[-8:] in (b'SITEURL1',b'SITEOFF1')
    n=u32(len(b)-12); url=b[-12-n:-12].decode()
    if b[-8:]==b'SITEOFF1':
        assert url=='https://example.net/calculator/'
        with ZipFile(path) as z:
            rows=z.read("offline/index.tsv").decode().splitlines()
            assert len(rows)==5
            assert b"#9466ff" in z.read("offline/colors.css")
            for row in rows: assert z.read("offline/"+row.split("\t")[2])
    else:
        assert url in ('https://example.com/','https://example.org/other')
    print(path.name,'verified x64 PE, embedded site icon and HTTPS payload:',url)
