"""Render independent phone plates. No edits to the HyperFrames master."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess

import moderngl as gl
import numpy as np
from PIL import Image

from model import BEND, HALF, mesh

HERE = Path(__file__).resolve().parent
BUILD = HERE.parent / 'build/duo/linked'
OUT = HERE.parent / 'out/duo/linked'
SHOT = json.loads((HERE / 'shot.json').read_text('utf-8'))
QUAD = """#version 330
out vec2 uv;
void main(){
    uv=vec2((gl_VertexID<<1)&2, gl_VertexID&2);
    gl_Position=vec4(uv*2.-1.,0.,1.);
}"""


def smooth(x, a, b):
    t = min(max((x-a)/(b-a), 0.), 1.)
    return t*t*(3.-2.*t)


def angle(t):
    # Ease the ends but give the optically linked 30–80 degree range time.
    def stroke(start, end):
        u = min(1., max(0., (t-start)/(end-start)))
        ramp = .18
        tail = min(u,1.-u)
        v = (tail**2/(2*ramp) if tail < ramp else tail-ramp/2) / (1.-ramp)
        return v if u <= .5 else 1.-v
    return stroke(*SHOT['open']) - stroke(*SHOT['close'])


def layout_key(t):
    # Render the exact layout shown at each frame. Share endpoint textures.
    return round(100000*smooth(angle(t)*180, *SHOT['reflow_degrees']))


def pose(t):
    # Shape-preserving cubic camera interpolation, with zero speed at holds.
    keys = np.array(SHOT['camera'])
    delta = np.diff(keys[:,1:],axis=0)/np.diff(keys[:,0,None],axis=0)
    m = np.zeros_like(keys[:,1:])
    m[1:-1] = np.where(delta[1:]*delta[:-1]>0,
                        2*delta[1:]*delta[:-1]/(delta[1:]+delta[:-1]+1e-12),0)
    i = np.clip(np.searchsorted(keys[:,0],t)-1,0,len(keys)-2)
    dt = keys[i+1,0]-keys[i,0]
    u = np.clip((t-keys[i,0])/dt,0,1)
    return (keys[i,1:]*(1-u)**2*(1+2*u)+keys[i+1,1:]*u**2*(3-2*u)
            + dt*u*(1-u)*((1-u)*m[i]-u*m[i+1]))


EYE = 400.  # mm from the hinge to the fixed reference eye
INNER = np.array([157.72,110.95])
COVER = np.array([77.22,112.35])
COVER_EDGE = 41.54 - COVER[0]/2


def fold_points(x, z, b):
    """Cross section in the stationary right leaf's coordinate system."""
    r_sin = BEND*np.sinc(b/np.pi)
    arc_z = r_sin*np.tan(.5*b)
    run = np.abs(x)-BEND
    dx = np.sign(x)*(r_sin + run*np.cos(b) - z*np.sin(b))
    dz = arc_z + run*np.sin(b) + z*np.cos(b)
    return (dx*np.cos(b) + dz*np.sin(b) - (r_sin-BEND),
            dz*np.cos(b) - dx*np.sin(b) + arc_z)


def ui_frame(b):
    # Project the cover's moving hinge edge. Use this *same* registration
    # for both displays, including the exposed part of the right leaf.
    degrees = 180.-np.degrees(2*b)
    x,z = fold_points(-COVER_EDGE,-5.2,b)
    pin = x*EYE/(EYE-z)
    x0,z0 = fold_points(-(COVER_EDGE+COVER[0]),-5.2,np.pi/2)
    settle = smooth(degrees,0,24)
    right = (1-settle)*x0*EYE/(EYE-z0) + settle*INNER[0]/2
    height = (1-settle)*COVER[1]*EYE/(EYE-z0) + settle*INNER[1]
    # At edge-on the virtual canvas finishes moving back to its native width.
    release = smooth(degrees,44,92)
    width = (1-release)*(right-pin)*951/466 + release*INNER[0]
    return right,width,height


def transform(t):
    yaw,pitch,roll,scale,y = pose(t)
    b = (1-angle(t))*np.pi*.5
    a,x,z = np.radians([yaw,pitch,roll])
    ca,cx,cz = np.cos([a,x,z])
    sa,sx,sz = np.sin([a,x,z])
    rotation = (np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]]) @
                np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]]) @
                np.array([[ca,0,sa],[0,1,0],[-sa,0,ca]]))
    # Pan *after* projection so framing never changes the apparent depth
    # or creates parallax between layers of the UI.
    d,h,w = np.array([(s*d,h,w) for s in [-1,1] for d in [BEND,HALF]
                      for h in [-58.9,58.9] for w in [0.,-5.2]]).T
    dx,dz = fold_points(d,w,b)
    xx,_,zz = rotation @ np.array([dx,h,dz])
    projected = xx*EYE/(EYE-zz)
    left = -3*np.logaddexp.reduce(-projected/3)
    right = 3*np.logaddexp.reduce(projected/3)
    center = (right+left)*.5
    limit = 1032/(right-left)
    scale = .5*(scale+limit-np.hypot(scale-limit,.15))
    return b,rotation,(-center,y/scale-center*np.tan(z)),scale


def capture(fps, still):
    times = still or [i/fps for i in range(round(SHOT['duration']*fps))]
    keys = sorted({layout_key(t) for t in times})
    frames = {str(i):i/100000 for i in keys}
    path = BUILD/'frames.json'
    path.write_text(json.dumps(frames))
    subprocess.run(['node',HERE/'capture.mjs',path], check=True)


class Renderer:
    def __init__(self, width, screenshots):
        self.screenshots = screenshots
        self.size = width, width*16//9
        ctx = self.ctx = gl.create_standalone_context(require=330)
        print(ctx.info['GL_RENDERER'],flush=True)
        self.shader = ctx.program(vertex_shader=(HERE/'device.vert').read_text(),
                                  fragment_shader=(HERE/'device.frag').read_text())
        vertices,indices = mesh()
        self.device = ctx.vertex_array(self.shader,[(ctx.buffer(vertices),'3f 3f 1f','pos','normal','material')],
                                       ctx.buffer(indices))
        self.shader['inside'] = 1
        self.shader['eye'] = EYE
        self.shader['maxBlur'] = SHOT['blur_px']
        self.shader['fixedImages'] = screenshots
        self.shader['cover'] = 0
        self.cover = self.texture('cover') if screenshots else None
        self.inner = None
        self.key = None

        size2 = tuple(v*2 for v in self.size)
        self.raw = ctx.texture(size2,4)
        self.scene = ctx.framebuffer([self.raw],ctx.depth_renderbuffer(size2))
        self.accum = ctx.texture(self.size,4,dtype='f2')
        self.accum.repeat_x = self.accum.repeat_y = False
        self.layers = ctx.framebuffer([self.accum])
        self.resolve = ctx.program(vertex_shader=QUAD,fragment_shader="""#version 330
            in vec2 uv; out vec4 color; uniform sampler2D layer; uniform float weight;
            void main(){color=texture(layer,uv)*weight;}""")
        self.resolve['layer'] = 2
        self.average = ctx.vertex_array(self.resolve,[])
        self.post = ctx.program(vertex_shader=QUAD,fragment_shader=(HERE/'post.frag').read_text())
        self.post['layer'] = 3
        self.finish = ctx.vertex_array(self.post,[])
        self.output = ctx.simple_framebuffer(self.size,components=4)
        ctx.blend_func = gl.ONE,gl.ONE

    def texture(self, key):
        if self.screenshots:
            path = HERE/SHOT['cover' if key=='cover' else 'inside']
        else:
            path = BUILD/f'ui/{key}.png'
        with Image.open(path) as im:
            tex = self.ctx.texture(im.size,3,im.convert('RGB').tobytes())
        tex.build_mipmaps()
        tex.repeat_x = tex.repeat_y = False
        tex.anisotropy = min(8.,self.ctx.max_anisotropy)
        return tex

    def frame(self,t,fps,samples):
        key = 0 if self.screenshots else layout_key(t)
        if key != self.key:
            if self.inner:
                self.inner.release()
            self.inner = self.texture(key)
            self.key = key
        (self.cover or self.inner).use(0)
        self.inner.use(1)
        self.layers.clear()
        self.resolve['weight'] = 1/samples
        for i in range(samples):
            time = t+((i+.5)/samples-.5)*SHOT['shutter']/fps
            b,rotation,offset,scale = transform(time)
            self.scene.use()
            self.scene.clear()
            self.ctx.enable_only(gl.DEPTH_TEST)
            self.shader['bend'] = b
            self.shader['rotation'].write(rotation.T.astype('f4').tobytes())
            self.shader['pan'] = tuple(offset)
            self.shader['uiFrame'] = ui_frame(b)
            self.shader['scale'] = scale
            self.shader['opening'] = angle(time)
            self.device.render()
            self.layers.use()
            self.ctx.enable_only(gl.BLEND)
            self.raw.use(2)
            self.average.render(vertices=3)
        self.ctx.enable_only(0)
        self.output.use()
        self.accum.build_mipmaps(max_level=7)
        self.accum.use(3)

    def pixels(self,alpha):
        self.post['transparent'] = alpha
        self.finish.render(vertices=3)
        return self.output.read(components=4)


def ffmpeg():
    exe = shutil.which('ffmpeg')
    if not exe:
        packages = Path(os.getenv('LOCALAPPDATA','.'))/'Microsoft/WinGet/Packages'
        exe = next(packages.glob('Gyan.FFmpeg*/*/bin/ffmpeg.exe'),None)
    if not exe:
        raise SystemExit('FFmpeg not found in PATH or WinGet')
    return exe


def encode(size, fps, alpha):
    name = 'iphone-duo-alpha.mov' if alpha else 'iphone-duo.mp4'
    codec = (['-c:v','prores_ks','-profile:v','4','-alpha_bits','16','-pix_fmt','yuva444p10le']
             if alpha else ['-c:v','libx264','-pix_fmt','yuv420p','-crf','14','-movflags','+faststart'])
    return subprocess.Popen([ffmpeg(),'-hide_banner','-loglevel','error','-y','-f','rawvideo',
        '-pix_fmt','rgba','-s','%dx%d'%size,'-r',str(fps),'-i','-','-an',
        '-vf','scale=out_color_matrix=bt709:out_range=tv','-colorspace','bt709',
        '-color_trc','bt709','-color_primaries','bt709',*codec,OUT/name],stdin=subprocess.PIPE)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--reuse-ui',action='store_true',help='use cached web frames')
    parser.add_argument('--screenshots',action='store_true',help='use the two fixed PNGs instead of responsive UI')
    parser.add_argument('--still',type=float,nargs='+',metavar='SECONDS')
    parser.add_argument('--alpha',action='store_true',help='also export a transparent ProRes 4444 master')
    parser.add_argument('--samples',type=int,default=5)
    args = parser.parse_args()
    if args.samples < 1:
        parser.error('--samples must be positive')
    a,b = SHOT['open']
    c,d = SHOT['close']
    if not 0 <= a < b <= c < d <= SHOT['duration']:
        parser.error('Check open/close times in shot.json')
    BUILD.mkdir(parents=True,exist_ok=True)
    OUT.mkdir(parents=True,exist_ok=True)
    fps = 60 if args.alpha else 30
    if not (args.screenshots or args.reuse_ui):
        capture(fps, args.still)
    r = Renderer(1080,args.screenshots)
    if args.still:
        for t in args.still:
            r.frame(t,30,1)
            Image.frombytes('RGBA',r.size,r.pixels(args.alpha)).save(BUILD/f'{t:.2f}.png')
        return
    pipes = {False:encode(r.size,30,False)}
    if args.alpha:
        pipes[True] = encode(r.size,60,True)
    try:
        for i in range(round(SHOT['duration']*fps)):
            r.frame(i/fps,fps,args.samples)
            for alpha,pipe in pipes.items():
                if alpha or i%(fps//30)==0:
                    pipe.stdin.write(r.pixels(alpha))
            if i%fps==0:
                print(f'{i/fps:.1f}s',flush=True)
    finally:
        for pipe in pipes.values():
            pipe.stdin.close()
        for pipe in pipes.values():
            if pipe.wait():
                raise RuntimeError('FFmpeg export failed')


if __name__ == '__main__':
    main()
