"""Builds assets/tapexec: tiny static aarch64 ELF. Usage on device: tapexec <program> [args]
Opens /dev/tun, creates TAP wwan0 (IFF_TAP|IFF_NO_PI), puts it on fd 9, then execs the program."""
import struct,sys
B=0x400000; H=64+56
movz=lambda d,i:0xD2800000|i<<5|d
mov=lambda d,m:0xAA0003E0|m<<16|d
SVC=0xD4000001
def build(code_len):
    P=H+code_len*4; ifr=P; path=P+40; c=[]
    pc=lambda:H+len(c)*4
    def adr(d,t): o=t-pc(); c.append(0x10000000|(o&3)<<29|((o>>2)&0x7ffff)<<5|d)
    fail=code_len-3
    def tbnz(): c.append(0xB7000000|31<<19|((fail-len(c))&0x3fff)<<5|0)
    c.append(0x910003F3)                      # mov x19,sp
    c.append(0x92800000|99<<5|0); adr(1,path); c+= [movz(2,2),movz(3,0),movz(8,56),SVC]; tbnz()   # openat
    c.append(mov(21,0))
    c+= [movz(1,0x54ca),0xF2A00000|0x4004<<5|1]; adr(2,ifr); c+=[movz(8,29),SVC]; tbnz()          # ioctl TUNSETIFF
    c+= [mov(0,21),movz(1,9),movz(2,0),movz(8,24),SVC]; tbnz()                                  # dup3(fd,9,0)
    c+= [0xF9400000|2<<10|19<<5|0, 0x91000000|16<<10|19<<5|1, 0xF9400000|19<<5|20,
         0x8B000000|20<<16|3<<10|19<<5|2, 0x91000000|16<<10|2<<5|2, movz(8,221),SVC]           # execve
    c+= [0xCB0003E0, movz(8,93), SVC]                                                           # exit(-x0)
    return c
n=len(build(40)); c=build(n); assert len(c)==n
data=b''.join(struct.pack('<I',x) for x in c)+b'wwan0'.ljust(16,b'\0')+struct.pack('<H',0x1002)+b'\0'*22+b'/dev/tun\0'
sz=H+len(data)
eh=b'\x7fELF\x02\x01\x01'+b'\0'*9+struct.pack('<HHIQQQIHHHHHH',2,183,1,B+H,64,0,0,64,56,1,0,0,0)
ph=struct.pack('<IIQQQQQQ',1,7,0,B,B,sz,sz,0x1000)
open('assets/tapexec','wb').write(eh+ph+data); print('tapexec',sz,'bytes')
