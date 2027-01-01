import bpy, math, sys, numpy as np
from mathutils import Vector
W,H,S,out,frames,total=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3]),sys.argv[4],[int(x) for x in sys.argv[5].split(',')],int(sys.argv[6])
bpy.ops.wm.read_factory_settings(use_empty=True); sc=bpy.context.scene; TAU=2*math.pi
def sheet(path,width,twist,thick,n=420,m=36):
    """A closed, rounded band of liquid glass: an oval cross section carried along a path."""
    t=np.linspace(0,1,n); P=np.array([path(x) for x in t]); T=np.gradient(P,axis=0); T/=np.linalg.norm(T,axis=1)[:,None]
    N=np.zeros_like(P); v=np.array([0,0,1.0]); v-=T[0]*v.dot(T[0]); N[0]=v/np.linalg.norm(v)
    for i in range(1,n): v=N[i-1]-T[i]*N[i-1].dot(T[i]); N[i]=v/np.linalg.norm(v)
    B=np.cross(T,N); a=np.linspace(0,TAU,m,endpoint=False); V=[]
    for i,x in enumerate(t):
        w=twist(x); c=N[i]*math.cos(w)+B[i]*math.sin(w); d=-N[i]*math.sin(w)+B[i]*math.cos(w); R=width(x); h=thick(x)
        for s in a: u=math.cos(s); V.append(P[i]+c*u*R+d*(math.sin(s)*h*(.35+.65*abs(u)**3)+.42*R*(1-u*u)))
    F=[(i*m+j,i*m+(j+1)%m,(i+1)*m+(j+1)%m,(i+1)*m+j) for i in range(n-1) for j in range(m)]+[tuple(range(m))[::-1],tuple((n-1)*m+j for j in range(m))]
    return V,F
def material():
    m=bpy.data.materials.new('g'); m.use_nodes=True; t=m.node_tree; N=t.nodes; L=t.links; b=N['Principled BSDF']; I=b.inputs
    I['Base Color'].default_value=(.97,.98,1,1); I['Roughness'].default_value=.015; I['IOR'].default_value=1.22; I['Transmission Weight'].default_value=1; I['Thin Film Thickness'].default_value=520; I['Thin Film IOR'].default_value=1.75
    lw=N.new('ShaderNodeLayerWeight'); lw.inputs['Blend'].default_value=.42; tc=N.new('ShaderNodeTexCoord'); no=N.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=.42; no.inputs['Detail'].default_value=.5; L.new(tc.outputs['Object'],no.inputs['Vector'])
    ad=N.new('ShaderNodeMath'); ad.operation='MULTIPLY_ADD'; L.new(lw.outputs['Facing'],ad.inputs[0]); ad.inputs[1].default_value=1.9; 
    mu=N.new('ShaderNodeMath'); mu.operation='MULTIPLY'; mu.inputs[1].default_value=1.5; L.new(no.outputs[0],mu.inputs[0]); L.new(mu.outputs[0],ad.inputs[2]); fr=N.new('ShaderNodeMath'); fr.operation='FRACT'; L.new(ad.outputs[0],fr.inputs[0])
    cr=N.new('ShaderNodeValToRGB'); e=cr.color_ramp; e.interpolation='B_SPLINE'; pts=[(0,(.0,.0,.0)),(.16,(.0,.03,.16)),(.3,(.0,.22,.95)),(.42,(.05,.75,.95)),(.52,(.95,.85,.35)),(.6,(1,.35,.12)),(.68,(.95,.05,.3)),(.77,(.45,.05,.8)),(.88,(.05,.05,.25)),(1,(0,0,0))]
    while len(e.elements)<len(pts): e.elements.new(.5)
    for q,(p,c) in zip(e.elements,pts): q.position=p; q.color=(*c,1)
    L.new(fr.outputs[0],cr.inputs[0]); pw=N.new('ShaderNodeMath'); pw.operation='POWER'; pw.inputs[1].default_value=1.7; L.new(lw.outputs['Facing'],pw.inputs[0]); st=N.new('ShaderNodeMath'); st.operation='MULTIPLY'; st.inputs[1].default_value=.5; L.new(pw.outputs[0],st.inputs[0])
    L.new(cr.outputs[0],I['Emission Color']); L.new(st.outputs[0],I['Emission Strength']); return m
mat=material()
def light(loc,to,size,col,e):
    l=bpy.data.lights.new('l','AREA'); l.shape='RECTANGLE'; l.size,l.size_y=size; l.color=col; l.energy=e; o=bpy.data.objects.new('l',l); o.location=loc; o.rotation_euler=(Vector(to)-Vector(loc)).to_track_quat('-Z','Y').to_euler(); sc.collection.objects.link(o); o.visible_camera=False
light((-4,-5,6),(0,0,0),(8,.5),(.85,.92,1),105); light((6,-3,2),(0,0,0),(1.1,7),(.4,.35,1),34); light((-7,-1,0),(0,0,0),(.5,7),(.25,.45,1),240); light((2,-3,-6),(0,0,0),(7,.5),(.6,.35,1),190); light((0,5,5),(0,0,0),(9,.7),(.5,.75,1),330); light((5,4,-3),(0,0,0),(.5,6),(1,.75,.45),20)
w=bpy.data.worlds.new('w'); sc.world=w; w.use_nodes=True; t=w.node_tree; bg=t.nodes['Background']; tc=t.nodes.new('ShaderNodeTexCoord'); se=t.nodes.new('ShaderNodeSeparateXYZ'); t.links.new(tc.outputs['Window'],se.inputs[0]); cr=t.nodes.new('ShaderNodeValToRGB'); t.links.new(se.outputs['Y'],cr.inputs[0]); cr.color_ramp.elements[0].color=(.0006,.0008,.003,1); cr.color_ramp.elements[1].color=(.002,.0018,.007,1); t.links.new(cr.outputs[0],bg.inputs[0])
c=bpy.data.cameras.new('c'); c.lens=46; o=bpy.data.objects.new('c',c); o.location=(0,-11,0); o.rotation_euler=(math.radians(90),0,0); sc.collection.objects.link(o); sc.camera=o
sc.render.engine='CYCLES'; cy=sc.cycles; cy.device='CPU'; cy.samples=S; cy.use_denoising=True; cy.max_bounces=10; cy.transmission_bounces=10; cy.caustics_refractive=False; cy.caustics_reflective=False; cy.use_adaptive_sampling=True; cy.adaptive_threshold=.05; cy.seed=3; sc.render.use_persistent_data=True
sc.view_settings.view_transform='Standard'; sc.view_settings.exposure=.15
sc.render.resolution_x,sc.render.resolution_y=W,H; sc.render.image_settings.file_format='PNG'
def scene(q):
    s=lambda k=0,a=1: a*math.sin(TAU*q+k)
    return [(lambda t:np.array([-4.9+6.2*t+1.5*math.sin(5.2*t+.3+s(0,.16)),.5*math.sin(4*t+s(1,.3)),-1.5+3.1*math.sin(3.5*t+.1+s(2,.12))*(.45+.7*t)]),lambda t:.25+1.5*math.sin(math.pi*min(1,t*1.02+.0))**.8,lambda t:4.1*t+.4+s(.5,.22),lambda t:.16+.05*s(3*t)),
            (lambda t:np.array([-2.6+7.4*t,1.6+.6*math.cos(4*t+s(0,.3)),3.0-4.6*t+1.5*math.sin(5*t+.6+s(1.5,.16))]),lambda t:.22+1.35*math.sin(math.pi*t)**.8,lambda t:-3.9*t+1.5+s(2.2,.22),lambda t:.15+.05*s(4*t+1)),
            (lambda t:np.array([-6.2+4.4*t,1.2,2.9-1.2*t+.9*math.sin(5*t+s(.7,.25))]),lambda t:.12+.75*math.sin(math.pi*t),lambda t:3.4*t+s(1,.25),lambda t:.12)]
ob=[]
for f in frames:
    for o in ob: bpy.data.objects.remove(o,do_unlink=True)
    ob=[]
    for k,(p,wi,tw,th) in enumerate(scene(f/total)):
        V,F=sheet(p,wi,tw,th); me=bpy.data.meshes.new('s'); me.from_pydata([tuple(x) for x in V],[],F); me.polygons.foreach_set('use_smooth',[True]*len(F)); me.materials.append(mat); o=bpy.data.objects.new('s',me); sc.collection.objects.link(o); ob.append(o)
    sc.render.filepath=out%f; bpy.ops.render.render(write_still=True)
