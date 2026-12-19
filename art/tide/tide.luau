local V=Vector.xy
local sin,pi=math.sin,math.pi
local function smooth(a:number,b:number,t:number):number
    local k=math.clamp((t-a)/(b-a),0,1)
    return k*k*(3-2*k)
end
local function pulse(t:number,a:number,b:number,c:number,d:number):number
    return smooth(a,b,t)*smooth(d,c,t)
end
local function pose(r:Renderer,x:number,y:number,angle:number,sx:number,sy:number)
    r:save()
    r:transform(Mat2D.withTranslation(x,y)*Mat2D.withRotation(angle)*Mat2D.withScale(sx,sy))
end
local function solid(c:number):Paint
    return Paint.with({color=c})
end
local function grad(x:number,y:number,x2:number,y2:number,a:number,b:number):Paint
    return Paint.with({gradient=Gradient.linear(V(x,y),V(x2,y2),{{position=0,color=a},{position=1,color=b}})})
end
local function line(r:Renderer,p:Path,c:number,w:number)
    r:drawPath(p,Paint.with({style='stroke',cap='round',join='round',thickness=w,color=c}))
end
local function begin(x:number,y:number):Path
    local p=Path.new()
    p:moveTo(V(x,y))
    return p
end
local function oval(x:number,y:number,w:number,h:number):Path
    local p=begin(x+w,y)
    local k=.552285
    p:cubicTo(V(x+w,y+h*k),V(x+w*k,y+h),V(x,y+h))
    p:cubicTo(V(x-w*k,y+h),V(x-w,y+h*k),V(x-w,y))
    p:cubicTo(V(x-w,y-h*k),V(x-w*k,y-h),V(x,y-h))
    p:cubicTo(V(x+w*k,y-h),V(x+w,y-h*k),V(x+w,y))
    p:close()
    return p
end
local function dot(r:Renderer,x:number,y:number,w:number,h:number,c:number)
    r:drawPath(oval(x,y,w,h),solid(c))
end
local function sparkle(r:Renderer,x:number,y:number,w:number,a:number,color:number)
    if w<.7 then return end
    pose(r,x,y,a,w,w)
    local p=begin(0,-1.14)
    p:cubicTo(V(.17,-.22),V(.18,-.22),V(1,0))
    p:cubicTo(V(.18,.22),V(.17,.22),V(0,1.14))
    p:cubicTo(V(-.17,.22),V(-.18,.22),V(-1,0))
    p:cubicTo(V(-.18,-.22),V(-.17,-.22),V(0,-1.14))
    p:close()
    r:drawPath(p,solid(color))
    r:restore()
end
type Scene={size:Vector,item:Property<number>?,phase:Property<number>?}
local function heart(r:Renderer,x:number,y:number,a:number,b:number)
    pose(r,x,y,a,b,b)
    local p=begin(0,18)
    p:cubicTo(V(-38,-7),V(-13,-30),V(0,-13))
    p:cubicTo(V(13,-30),V(38,-7),V(0,18))
    p:close()
    line(r,p,0xffffffff,5)
    r:drawPath(p,grad(0,-22,10,17,0xffff94a8,0xffff2869))
    dot(r,-10,-10,4,3,0xffffe0f0)
    r:restore()
end
local function sparks(r:Renderer,t:number,item:number)
    local b=pulse(t,0,.16,.55,1)
    if b<=0 then return end
    for k=1,11 do
        local u=(k*2.4+.8)
        local reach=(36+58*smooth(0,.6,t)+12*(k%2))
        local x=128+reach*math.cos(u)
        local y=121+reach*sin(u)+t*t*17
        local sz=(6+5*(k%3))*pulse(t,(k%3)*.04,.25,.45+.11*(k%3),1)
        sparkle(r,x,y,sz+.9*b,u+t*1.6,0xffffffff)
        sparkle(r,x,y,sz*.77,u+t*1.6,if item==4 then 0xffff8ba3 else 0xffffd227)
    end
    if item==4 then
        heart(r,127+27*sin(t*5),112-81*t,-.27+.5*t,b*1.13)
        heart(r,64+24*t,104-48*t,-.37,b*.57)
    elseif item==5 then
        pose(r,132,104-48*t,.12*sin(10*t),b*1.2,b*1.2)
        local p=begin(-19,-3)
        p:lineTo(V(-5,12))
        p:lineTo(V(26,-21))
        line(r,p,0xffffffff,19)
        line(r,p,0xff28cb71,11)
        r:restore()
    end
end
local function gesture(r:Renderer,t:number,mode:number)
    local press=math.max(0,sin(t*pi*2))
    local slide=sin(2*pi*t)
    local x=128
    local y=116
    if mode==0 then x+=slide*66
    elseif mode==1 then x+=math.floor(t*3)*69-69;press=sin(t*3*pi)^4
    else y+=math.cos(t*2*pi)*51 end
    if mode~=1 then
        pose(r,128,116,if mode==2 then pi/2 else 0,1,1)
        local p=begin(-87,0);p:lineTo(V(87,0));line(r,p,0x65ffffff,12)
        for i=-1,1,2 do
            p=begin(68*i,-18);p:lineTo(V(91*i,0));p:lineTo(V(68*i,18));line(r,p,0xffffffff,12)
        end
        r:restore()
    else
        for i=-1,1 do dot(r,128+69*i,116,24,24,0x68ffffff) end
    end
    dot(r,x,y,30+12*press,30+12*press,0x61ffffd7)
    dot(r,x,y,24-6*press,24-6*press,0xffffcf29)
    pose(r,x,y+4+5*press,-.24+.2*slide,.94,.94-.2*press)
    local h=begin(-11,56)
    h:lineTo(V(-36,37));h:cubicTo(V(-50,24),V(-37,12),V(-17,24))
    h:lineTo(V(-10,28));h:lineTo(V(-10,0));h:cubicTo(V(-10,-17),V(10,-17),V(10,0))
    h:lineTo(V(10,19));h:cubicTo(V(50,18),V(54,43),V(35,65))
    h:cubicTo(V(22,74),V(-2,70),V(-11,56));h:close()
    line(r,h,0xff32205d,10)
    r:drawPath(h,grad(-6,0,18,57,0xffffffff,0xffdfd9ff))
    r:restore()
end
local function draw(s:Scene,r:Renderer)
    local t=if s.phase then math.clamp(s.phase.value,0,1) else 0
    local item=if s.item then math.round(s.item.value) else 0
    pose(r,0,0,0,s.size.x/256,s.size.y/256)
    if item<3 then gesture(r,t,item) else sparks(r,t,item) end
    r:restore()
end
local function resize(s:Scene,size:Vector)
    s.size=size
end
local function init(s:Scene,context:Context):boolean
    local vm=context:viewModel()
    if vm then s.phase=vm:getNumber('phase');s.item=vm:getNumber('item') end
    return true
end
local function advance(s:Scene,dt:number):boolean
    return true
end
return function(context:Context):Layout<Scene>
    return {size=V(256,256),init=init,resize=resize,advance=advance,draw=draw}
end
