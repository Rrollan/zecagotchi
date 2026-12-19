"""Rebuild the Zcash medal geometry on Pip's animated scarf rig, in place. Idempotent."""
from pathlib import Path
import math,struct
asset=Path(__file__).resolve().parents[1]/'app/src/main/assets/pip.lime'
data=asset.read_bytes()
magic,n,k,count=struct.unpack_from('<4I',data)
assert magic==0x50495035
offset=16+n*k*80
out=bytearray(data[:offset])
def shape(node,bars):
    points=[];indices=[]
    for x1,y1,x2,y2,width in bars:
        length=math.hypot(x2-x1,y2-y1)
        dx=-(y2-y1)*width/length/2
        dy=(x2-x1)*width/length/2
        start=len(points)
        for x,y in [(x1-dx,y1-dy),(x2-dx,y2-dy),(x2+dx,y2+dy),(x1+dx,y1+dy)]:
            points.extend((x,y,.133,0,0,1,0,0,0,0,0))
        indices.extend(start//11+i for i in [0,1,2,2,3,0])
    return struct.pack('<6i',node,11,0,len(points)//11,11,len(indices))+struct.pack('<%df%dH'%(len(points),len(indices)),*points,*indices)
for i in range(count):
    p,c,h,v,s,idx=struct.unpack_from('<6i',data,offset)
    end=offset+24+v*s*4+idx*2
    if p==43:out+=shape(p,[(-.15,.128,.15,.128,.075),(0,.14,0,.22,.07)])
    elif p==44:out+=shape(p,[(-.121,-.115,.121,.115,.087)])
    elif p==45:out+=shape(p,[(-.15,-.128,.15,-.128,.075),(0,-.14,0,-.22,.07)])
    else:out+=data[offset:end]
    offset=end
assert offset==len(data)
asset.write_bytes(out)
