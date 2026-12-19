"""Author the three articulated, Y-up island GLBs. Requires Python 3, numpy and scipy.
Run from the repository root. No rendering packages or raw models needed by Android.
Units, joint names, and interleaved vertex layout are shared with FriendRig.kt.
"""
import json
import struct
from math import sin, cos, pi
from pathlib import Path
import numpy as np
from scipy.spatial.transform import Rotation
from scipy.interpolate import CubicSpline

OUT = Path('app/src/main/assets/friends')
OUT.mkdir(exist_ok=True, parents=True)
NIGHT, SMILE, SNOW, GOLD = '281735', '401433', 'fffdfa', 'ffba22'

def joint(name, pivot, parent='Root'):
    joints[name] = (np.array(pivot, float), parent, [])

def rot(z=0, y=0, x=0):
    return Rotation.from_euler('ZYX', [z,y,x], degrees=True).as_matrix()

def grid(node, points, color, finish=0, reverse=False):
    v = points.reshape(-1,3)
    m, n = points.shape[:2]
    a = np.arange((m-1)*n)
    b = (a//n)*n+(a+1)%n
    tri = np.stack((a,b,a+n,a+n,b,b+n),1).reshape(-1,3)
    if reverse: tri = tri[:,::-1]
    ab = v[tri[:,1]]-v[tri[:,0]]
    ac = v[tri[:,2]]-v[tri[:,0]]
    normals = np.cross(ab,ac)
    norm = np.zeros_like(v)
    for k in range(3): np.add.at(norm,tri[:,k],normals)
    for row in (norm[:n],norm[-n:]):
        row[:] = row.mean(0)
    norm /= np.maximum(1e-10,np.linalg.norm(norm,axis=1,keepdims=True))
    joints[node][2].append((v,norm,tri,color,finish))

def oval(node, col, center, scale, ang=0, yaw=0, tilt=0, deform=None, finish=0, seg=20):
    a, b = np.meshgrid(np.arange(seg)*(2*pi/seg),np.linspace(-pi/2,pi/2,seg//2+1))
    x,y,z = np.sin(a)*np.cos(b),np.sin(b),np.cos(a)*np.cos(b)
    if deform: x,y,z = deform(x,y,z)
    grid(node, np.stack([x,y,z],-1)*scale @ rot(ang,yaw,tilt).T+center, col,finish)

def stroke(node,col,knots,finish=0,rings=22,n=10,squash=1):
    # Sweep with a parallel-transported normal so the silhouette stays continuous.
    points = CubicSpline(np.linspace(0,1,len(knots)),knots)(np.linspace(0,1,rings))
    tangent=np.gradient(points[:,:3],axis=0)
    tangent/=np.linalg.norm(tangent,axis=1,keepdims=True)
    ring=np.arange(n)*2*pi/n
    axis=np.eye(3)[np.argmin(np.abs(tangent[0]))]
    xyz=[]
    for (x,y,z,r),d in zip(points,tangent):
        axis-=np.dot(axis,d)*d;axis/=np.linalg.norm(axis)
        other=np.cross(d,axis)
        xyz.append([x,y,z]+max(.00001,r)*(np.cos(ring)[:,None]*axis+np.sin(ring)[:,None]*other*squash))
    grid(node,np.stack(xyz),col,finish)

def leaf(x,y,z):
    return x*(1-.34*y),y,z*(1-.31*y)

def plump(x,y,z):
    return x*(1-.11*y),y,z*(1-.085*y)

def cheek_surface(x,y):
    return hz+rz*np.sqrt(np.maximum(.01,1-(x/(rx*(1-.11*(y-hy)/ry)))**2-((y-hy)/ry)**2))*(1-.085*(y-hy)/ry)

def patch(node,col,x,y,w,h,depth,shape=lambda x,y:(x,y),mat=0):
    def curve(x0,y0,z0):
        u,v=shape(x0,y0)
        X,Y=x+w*u,y+h*v
        return X,Y,cheek_surface(X,Y)+depth+z0*.012
    oval(node,col,(0,0,0),1,deform=curve,finish=mat,seg=32)

def face(kind,base):
    global hz,hy,rx,ry,rz
    hy,hz,rx,ry,rz = [(0.14,.235,1.095,.905,.835),(.26,.145,1.075,.89,.779),(.32,.133,1.034,.94,.855)][kind]
    joint('Head',(0,hy,hz))
    oval('Head',base,(0,hy,hz),(rx,ry,rz),deform=plump,seg=44)
    ey=hy+.192
    fw=[.411,.423,.405][kind]
    for d,side in [(-1,'L'),(1,'R')]:
        x=d*fw
        z=cheek_surface(x,ey)-.098
        if kind==2:
            oval('Head','fff2cc',(d*.352,hy-.102,.436),(.64,.694,.563),ang=-d*11,seg=32)
            z+=.117
        if kind!=2:
            if d<0: patch('Head',['ffba61','cb87f9'][kind],0,hy-.451,.82,.386,.008,lambda x,y:(x,y-.12*x*x))
        eye='Eye.'+side
        pupil='Gaze.'+side
        joint(eye,(x,ey,z),'Head')
        joint(pupil,(x,ey,z+.20),eye)
        oval(eye,'fffefd',(x,ey,z),(.411,.445,.275),yaw=d*12,finish=1,seg=32)
        px=x-d*.072
        oval(pupil,NIGHT,(px,ey-.038,z+.248),(.218,.273,.095),yaw=d*9,finish=2,seg=28)
        oval(pupil,'ffffff',(px-.067,ey+.054,z+.337-d*.010),(.070,.076,.023),finish=3,seg=16)
        # A domed lid sits outside the sclera and shades the top of the pupil.
        lip=[.424,.536,.447][kind]+(.13*d if kind==0 else .032*d)
        tilt=[-6,-12,9][kind]*d
        angle=np.arange(32)*(2*pi/32)
        lat=np.linspace(lip,pi/2,10)
        row=np.array([.001,.71,.922,.981,1])
        section=np.r_[row*cos(lip),np.cos(lat[1:])]
        level=np.r_[[sin(lip)+.09,sin(lip)+.023,sin(lip)-.006,sin(lip)+.01,sin(lip)+.054],np.sin(lat[1:])]
        lid=np.stack([section[:,None]*np.sin(angle)*.438,np.outer(level,np.ones(32))*.476,
                      section[:,None]*np.cos(angle)*.367],axis=2)
        grid(eye,lid@rot(tilt,d*8).T+[x,ey,z],['ff9628','aa62f6','ffd72a'][kind],8)
        if kind==1:
            stroke(eye,'512973',[(x+.318*d,ey+.133,z+.138,0),(x+.394*d,ey+.109,z+.024,.046),
                                   (x+.527*d,ey+.197,z-.012,0)],rings=12)
        if kind!=2:
            if d<0: patch('Head',['f24436','ff689c'][kind],d*.697,hy-.263,.13,.060,.027)
            for j in range(2):
                patch('Head',['ae3131','7f2cb4'][kind],d*(.452+.097*j),hy-.256-.029*j,.026,.028,.039)
        else:
            oval('Head','ff9570',(d*.64,hy-.305,.897),(.119,.053,.035),yaw=d*27,seg=16)
    mouthY=hy-.334
    joint('Smile',(0,mouthY,cheek_surface(0,mouthY)),'Head')
    if kind!=2:
        def laugh(x,y):return x*(1+.30*y),y+.54*x*x
        patch('Smile',SMILE,0,mouthY,.313,.156,.042,laugh,4)
        patch('Smile','ff5278',0,mouthY-.075,.151,.063,.063,lambda x,y:(x,y+.21*x*x),5)
        if kind==1:
            for d in (-1,1):
                oval('Smile',SNOW,(d*.207,mouthY+.096,cheek_surface(d*.207,mouthY+.096)+.052),(.038,.077,.031),
                     ang=180+d*12,deform=leaf,seg=16)
    else:
        oval('Smile','eb6018',(0,mouthY,1.034),(.25,.178,.211),seg=24)
        oval('Smile',SMILE,(0,mouthY+.021,1.13),(.244,.117,.156),finish=4)
        oval('Smile','ff6897',(0,mouthY-.038,1.248),(.126,.049,.049))
        oval('Head','ffa018',(0,mouthY+.138,1.121),(.282,.116,.26),tilt=12,seg=28)

def clasp(y,z):
    # Embossed gold Z with two short stems, set in a plum enamel field.
    oval('Root',GOLD,(0,y,z),(.173,.173,.055),finish=6,seg=24)
    oval('Root','312246',(0,y,z+.028),(.144,.144,.045),seg=24)
    for i in (-1,1):
        oval('Root',GOLD,(0,y+i*.058,z+.074),(.085,.019,.012),finish=6,seg=12)
        oval('Root',GOLD,(0,y+i*.087,z+.073),(.018,.035,.012),finish=6,seg=12)
    oval('Root',GOLD,(0,y,z+.078),(.103,.019,.012),ang=38,finish=6,seg=12)

def mango():
    # Ribbed scallop shell, with three cream markings on the crown.
    def flute(x,y,z):
        k=1+.055*np.cos(14*np.arctan2(x,y))*np.minimum(1,(x*x+y*y)*3)
        return x*k,y*k,z*k
    oval('Root','ffac17',(0,.246,-.316),(1.26,1.163,.806),deform=flute,seg=64)
    for j in range(-3,4):
        a=j*.421
        oval('Root','ffdb45' if j%2==0 else 'ffc027',(sin(a)*.78,.35+cos(a)*.745,-.148),
             (.291,.392,.485),ang=-j*24,deform=plump,seg=20)
    face(0,'ff7727')
    oval('Root','fb5622',(0,-.517,.047),(.847,.516,.677),seg=28)
    oval('Root','ffe6ac',(0,-.649,.447),(.602,.383,.387),seg=24)
    for d,side in [(-1,'L'),(1,'R')]:
        feel='Tuft.'+side
        joint(feel,(.214*d,.87,.47),'Head')
        stroke(feel,'f95522',[(.214*d,.78,.47,0),(.236*d,.96,.494,.054),(.317*d,1.157,.491,0)])
        oval(feel,'fe5b26',(.317*d,1.146,.49),(.115,.128,.116))
        for j in range(3):
            leg='Leg'+str(j)+'.'+side
            x=d*(.824-j*.208);z=.0+j*.275
            joint(leg,(x,-.615,z))
            stroke(leg,'fa6229',[(x,-.526,z,0),(x+.136*d,-.68,z,.149),(x+.27*d,-.941,z+.053,.115),
                                   (x+.33*d,-1.046,z+.105,0)],rings=16)
            oval(leg,'ff8325',(x+.282*d,-1.012,z+.092),(.139,.119,.177),ang=21*d,seg=16)
        arm='Arm.'+side;hand='Tip.'+side
        joint(arm,(.82*d,-.476,.48))
        stroke(arm,'e9431c',[(.64*d,-.48,.44,0),(.94*d,-.496,.59,.149),(1.24*d,-.31,.76,.142),(1.34*d,-.24,.772,0)])
        oval(arm,'ff4922',(1.279*d,-.142,.772),(.377,.381,.312),seg=28)
        oval(arm,'ff5523',(1.449*d,.062,.778),(.219,.413,.266),ang=-d*27,deform=leaf,seg=22)
        joint(hand,(1.27*d,-.13,.78),arm)
        oval(hand,'ff6923',(1.11*d,.044,.798),(.151,.295,.234),ang=d*14,deform=leaf,seg=22)
    clasp(-.763,.84)

def lumi():
    oval('Root','8640cd',(0,-.54,0),(.625,.65,.517),deform=plump,seg=32)
    oval('Root','efb9ff',(0,-.65,.268),(.48,.476,.325),seg=26)
    face(1,'aa5feb')
    for d,side in [(-1,'L'),(1,'R')]:
        ear='Tuft.'+side
        joint(ear,(d*.671,.733,-.091),'Head')
        oval(ear,'8838c9',(d*.808,1.05,-.096),(.455,.751,.269),ang=-d*23,deform=leaf,seg=30)
        oval(ear,'ff70a6',(d*.849,1.086,.055),(.318,.528,.176),ang=-d*23,deform=leaf,seg=28)
        oval('Root','6429aa',(d*.325,-1.104,.194),(.233,.208,.278),ang=-d*24)
        wing='Arm.'+side
        joint(wing,(d*.505,-.392,-.105))
        # A tapered membrane with scalloped trailing edge and a curved leading rib.
        def wing_shape(x,y,z):
            u=(x+1)/2
            h=np.sqrt(np.maximum(.0001,1-x*x))
            top=.52*np.sin(2.94*u)+.114*u
            bot=-.551+.33*u+.16*np.sin(3*pi*u)**2
            mid=.5*(bot+top)
            Y=(y*(top-bot)*.5/h+mid)*np.minimum(1,3*h)+(.11*u)*np.maximum(0,1-3*h)
            return d*(.48+1.37*u),-.459+Y,-.198+.149*z+.14*u*u
        oval(wing,'ed69be',(0,0,0),1,deform=wing_shape,seg=48)
        if d<0:
            v,n,f,c,m=joints[wing][2][-1]
            joints[wing][2][-1]=(v,-n,f[:,::-1],c,m)
        stroke(wing,'8033bb',[(d*.46,-.49,-.178,0),(d*.725,-.149,-.148,.109),
                       (d*1.102,.071,-.103,.108),(d*1.548,-.037,-.042,.079),(d*1.856,-.344,-.045,0)])
        for q in [.33,.66]:
            stroke(wing,'b639aa',[(d*1.034,.019,-.118,0),(d*(.795+q*.7),-.303,-.016,.047),
                    (d*(.48+1.37*q),-1.01+.33*q,-.151,0)],rings=14)
    for j in range(-2,3):
        oval('Root','f3c8ff',(j*.183,-.589+abs(j)*.055,.502),(.165,.228,.134),ang=-j*16)
    joint('Gem',(0,.984,.642),'Head')
    oval('Gem','51f8fb',(0,.972,.636),(.15,.21,.102),ang=0,finish=7,seg=8)
    clasp(-.719,.615)

def puff():
    oval('Root','ffbd22',(0,-.568,.0),(.854,.719,.686),deform=plump,seg=32)
    oval('Root','fff1ce',(0,-.636,.29),(.70,.606,.522),seg=28)
    face(2,'ffcd23')
    for d,side in [(-1,'L'),(1,'R')]:
        wing='Arm.'+side;tip='Tip.'+side
        joint(wing,(.681*d,-.438,0))
        oval(wing,'ffb311',(d*.958,-.476,.051),(.309,.499,.19),ang=-d*74,deform=leaf,seg=24)
        joint(tip,(d*1.097,-.427,.044),wing)
        for j in range(3):
            oval(tip,'ffcb17' if j<2 else 'ffe358',(d*(1.22+.056*j),-.686+j*.161,.125),
                 (.17,.385+j*.048,.118),ang=-d*(112-18*j),deform=leaf,seg=18)
        foot='Leg0.'+side
        joint(foot,(d*.352,-1.045,.136))
        oval(foot,'ff8324',(d*.364,-1.226,.169),(.255,.124,.321))
        for j in range(-1,2):
            oval(foot,'ff8e23',(d*.354+j*.133,-1.224,.383),(.127,.113,.218),yaw=j*11,seg=16)
        crest='Tuft.'+side
        joint(crest,(0,1.133,.017),'Head')
        oval(crest,'ffca17',(d*.107,1.296+d*.05,.169),(.136,.312,.158),ang=-37-d*14,deform=leaf)
    joint('Scarf',(-.57,-.45,.166))
    for j in range(2):
        stroke('Scarf','0bc1b8' if j==0 else '059cbd',[(-.456,-.465,.162,.006),(-.702,-.445,.22,.131),
          (-1.111,-.477-j*.206,.196,.125),(-1.535,-.321-j*.29,.206,.005)],squash=.62)
    oval('Root','00c9bd',(0,-.441,.162),(.871,.241,.745),ang=3,seg=28)
    clasp(-.55,.892)

def serialize(kind, name):
    # All joints share the vertex buffer. A primitive indexes only its local range.
    names=list(joints)
    data=bytearray()
    doc=dict(asset=dict(version="2.0",generator="Pip • Island studio"),scene=0,scenes=[dict(nodes=[0])],
             materials=[dict(name="Soft enamel",pbrMetallicRoughness=dict(metallicFactor=0,roughnessFactor=.58),doubleSided=True)],
             bufferViews=[],accessors=[],meshes=[],nodes=[],animations=[])
    def chunk(buf,**etc):
        data.extend(bytes(-len(data)%4))
        doc['bufferViews'].append(dict(buffer=0,byteOffset=len(data),byteLength=len(buf),**etc))
        data.extend(buf)
        return len(doc['bufferViews'])-1
    def acc(view,off,fmt,count,ty,**etc):
        doc['accessors'].append(dict(bufferView=view,byteOffset=off,componentType=fmt,count=count,type=ty,**etc))
        return len(doc['accessors'])-1
    vertices=bytearray()
    elements=bytearray()
    for j,key in enumerate(names):
        pivot,parent,parts=joints[key]
        delta=pivot-joints[parent][0] if parent else pivot
        node=dict(name=key,translation=delta.tolist())
        sub=[k for k,child in enumerate(names) if joints[child][1]==key]
        if sub: node['children']=sub
        doc['nodes'].append(node)
        if not parts: continue
        start=len(vertices);offset=len(elements);count=0
        points=[]
        for v,n,idx,col,finish in parts:
            elements.extend((idx+count).astype('<u2').tobytes())
            points.append(v-pivot)
            srgb=np.frombuffer(bytes.fromhex(col),np.uint8)/255.
            rgb=np.where(srgb<=.04045,srgb/12.92,((srgb+.055)/1.055)**2.4)
            block=np.empty((len(v),10),dtype='<f4')
            block[:,:3]=v-pivot
            block[:,3:6]=n
            block[:,6:9]=rgb
            block.view('u1')[:,36:40]=[j,finish,255,0]
            vertices.extend(block.tobytes())
            count+=len(v)
        coords=np.vstack(points).astype('<f4')
        attrs={'POSITION':acc(0,start,5126,count,'VEC3',min=coords.min(0).tolist(),max=coords.max(0).tolist()),
               'NORMAL':acc(0,start+12,5126,count,'VEC3'),
               'COLOR_0':acc(0,start+24,5126,count,'VEC3'),
               '_RIG':acc(0,start+36,5121,count,'VEC4')}
        elem=acc(1,offset,5123,(len(elements)-offset)//2,'SCALAR')
        node['mesh']=len(doc['meshes'])
        doc['meshes'].append(dict(name=key,primitives=[dict(attributes=attrs,indices=elem,material=0)]))
    assert len(vertices)//40 < 65536
    chunk(vertices,target=34962,byteStride=40)
    chunk(elements,target=34963)
    # The exchange format includes a loop and a one-shot reaction. Runtime animation
    # uses independent controls instead, so movement follows touch and note timing.
    def animation(title, duration, happy):
        times=np.linspace(0,duration,int(30*duration)+1,dtype='<f4')
        track=acc(chunk(times.tobytes()),0,5126,len(times),'SCALAR',min=[0],max=[duration])
        clip=dict(name=title,samplers=[],channels=[])
        def keys(j,channel,q):
            arr=np.array(q,dtype='<f4')
            out=acc(chunk(arr.tobytes()),0,5126,len(times),'VEC'+str(arr.shape[1]))
            clip['channels'].append(dict(sampler=len(clip['samplers']),target=dict(node=j,path=channel)))
            clip['samplers'].append(dict(input=track,output=out,interpolation='LINEAR'))
        p=times*2*pi/duration
        beat=np.sin(p*(2 if happy else 4))
        wave=np.sin(p if happy else p*2)
        rise=np.sin(p/2)**4 if happy else np.zeros_like(p)
        zero=np.zeros_like(p)
        for j,key in enumerate(names):
            d=-1 if key.endswith('.L') else 1
            r=y=a=zero
            if key=='Root':
                keys(j,'translation',np.stack([zero, (.024 if kind==0 else .115)*beat+.53*rise,zero],1))
                r=2*wave+9*rise
            elif key=='Head':
                r=4*wave-14*rise;y=10*np.sin(p);a=3*beat
            elif key.startswith('Eye.'):
                ratio=np.clip(np.abs(times-duration*.748)*11,.065,1)
                keys(j,'scale',np.stack([zero+1,ratio,zero+1],1))
            elif key.startswith('Arm.'):
                r=d*(np.sin(p*([3,7,8][kind] if not happy else 4)+d*.45)*[12,26,36][kind]+35*rise)
                y=beat*d*11
            elif key.startswith('Leg'):r=d*beat*14
            elif key.startswith('Tuft'):r=-wave*d*7
            elif key.startswith('Tip'):r=11*d*beat
            elif key=='Scarf':r=12*beat
            else: continue
            if key.startswith('Eye.'): continue
            angles=np.stack([r+zero,y+zero,a+zero],1)
            keys(j,'rotation',Rotation.from_euler('ZYX',angles,degrees=True).as_quat())
        doc['animations'].append(clip)
    animation('Idle',4,False)
    animation('Cheer',1.5,True)
    data.extend(bytes(-len(data)%4))
    doc['buffers']=[dict(byteLength=len(data))]
    desc=json.dumps(doc,separators=(',',':')).encode()
    desc+=b' ' * (-len(desc)%4)
    package=struct.pack('<4sIII4s',b'glTF',2,len(desc)+len(data)+28,len(desc),b'JSON')+desc+struct.pack('<I4s',len(data),b'BIN\0')+data
    (OUT/(name+'.glb')).write_bytes(package)
    print(name,len(names),'pivots,',len(vertices)//40,'vertices,',len(elements)//6,'triangles')
if __name__=='__main__':
    for i,f in enumerate([mango,lumi,puff]):
        joints={}
        joint('Root',(0,0,0),None)
        f()
        serialize(i,f.__name__)
