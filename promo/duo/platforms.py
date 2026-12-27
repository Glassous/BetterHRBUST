"""Build the six product plates and the opening-only Duo clip for the promo."""
from functools import lru_cache
import json
from pathlib import Path
import subprocess
import sys

import moderngl as gl
import numpy as np
from PIL import Image

from model import build_mesh
from render import ffmpeg, OUT as DUO, SHOT

HERE = Path(__file__).resolve().parent
PROMO = HERE.parent
SCREENS = PROMO/'assets/screens'
DEST = SCREENS/'devices'
VIDEOS = PROMO/'assets/videos'
# W, H, thickness, corner radius, active W/H, camera yaw & elevation (deg).
# The two Windows displays share one geometry and take different textures.
SHELLS = {
    'iphone18pro': (71.9,150,8.75,13.1,66.6,144.8, 8, 1.8),
    'xiaomi18':    (72,151.8,8.41,10,67.5,146.9,-8, 1.8),
    'ipadpro13':   (281.6,215.5,5.1,16,264.8,198.6,0,2.5),
    'macbook':     (312.6,216,4.3,10,305,202,0,9),
    'windows':     (319,211,4.4,7,309,194,5,10),
}
PLATES = {
    'iphone': ('iphone18pro','ios/ios-dashboard-light'),
    'android': ('xiaomi18','android/android-timetable-light'),
    'ipad': ('ipadpro13','ios/ios-ipad-landscape-academic-light'),
    'desktop': ('macbook','desktop/desktop-timetable-dark'),
    'web': ('windows','web/web-process-light'),
    'tui': ('windows','tui/tui-scores-dark'),
}
# Material ids shared with platforms.frag
METAL, GLASS, LCD, BLACK, LENS, DECK, KEY, TRACKPAD, HINGE, SPEAKER = range(10)


@lru_cache(maxsize=None)
def model(name, aspect):
    w,h,d,r,sw,sh,_,_ = dimensions(name, aspect)
    laptop = name in ('macbook','windows')
    mac = name == 'macbook'
    def assemble(grid, slab):
        def part(cx,cy,width,height,z,thick,rad,mat,axis='z',steps=4):
            bevel = min(thick*.45,rad*.65,1.4)
            slab(cx-width/2,cx+width/2,cy-height/2,cy+height/2,z-thick,z,
                 (rad,rad),bevel,mat,axis,steps)
        part(0,0,w,h,0,d,r,METAL,steps=8)
        part(0,0,w-1.8,h-1.8,.51,1.15,r-.9,GLASS,steps=8)
        y = 3 if laptop else 0
        part(0,y,sw,sh,.57,.10,max(.9,r-(w-sw)/2),LCD,steps=8)
        # Machined sensor openings on the glass. The Mac camera sits above the app.
        if name in ('iphone18pro','macbook','xiaomi18'):
            width,height = {'iphone18pro':(17.7,4.5),'macbook':(24,6.4),'xiaomi18':(3.85,3.85)}[name]
            cy = y+sh/2-(5.4 if mac else 4.15)
            part(0,cy,width,height,.65,.14,height/2,BLACK)
            part((width-height)*.43,cy,height*.54,height*.54,.71,.08,height*.27,LENS)
        else:
            cy = (h+sh)*.25+y*.5
            part(0,cy,3.8,3.8,.64,.15,1.9,LENS)
        if not laptop:
            for side in (1,-1):
                if name=='ipadpro13':
                    continue
                for loc,length in ([(23,17),(-35,15)] if side>0 else [(46,8),(24,13),(6,13)]):
                    if name=='xiaomi18' and side<0:
                        continue
                    if name=='xiaomi18' and loc<0:
                        loc,length = 2,12
                    part(-d/2,loc,3.15,length,side*w/2+(.85 if side>0 else .2),
                         1.05,1.55,METAL,'x')
            if name=='ipadpro13':
                for x in (85,100):
                    part(x,-2.5,12,2.5,h/2+.87,1.2,1.2,METAL,'y')
            return

        # Horizontal base. X/Z run across the keyboard and Y is its elevation.
        deck = -h/2-1
        depth = 212 if mac else 205
        def base(x,z,width,length,lift,thickness,rad,material,steps=3):
            part(x,z,width,length,deck+lift,thickness,rad,material,'y',steps)
        base(0,depth/2-3,w,depth,0,10.6,10 if mac else 6,DECK,6)
        for x in ([0] if mac else [-108,108]):
            base(x,3,259 if mac else 56,7,2.8,4,2.6,HINGE)
        for x in (-140,140):
            base(x,70,15,105,.14,.25,2,SPEAKER)
        base(0,69,257,109,.36,.58,5,BLACK)
        # Individual rows, modifier keys, spacebar and trackpad.
        for row,units in enumerate([[1]*14,[1]*13+[1.7],[1.5]+[1]*12+[1.2],
                                    [1.75]+[1]*11+[2],[2.25]+[1]*10+[2.45],
                                    [1,1,1.3,1.4,5.3,1.4,1.3,1,1,1]]):
            unit = 251/sum(units)
            left = -125.5
            for length in units:
                key = length*unit
                base(left+key/2,25+row*17.5,key-1.4,15.8,1.5,1.28,1.7,KEY,1)
                left += key
        base(0,162,130 if mac else 116,65,.18,.38,4,TRACKPAD)
        base(0,depth-3,56,4,.3,.6,1.9,HINGE)
    return build_mesh(assemble)


def dimensions(shell, aspect):
    # Retain the side rails and the original bezel thickness. Move the
    # top/bottom rails to the screenshot's exact aspect, including the lid.
    w,h,d,r,sw,sh,yaw,pitch = SHELLS[shell]
    actual = sw/aspect
    if abs(actual/sh-1) > .09:
        raise ValueError(f'Recapture {shell} at a compatible aspect ratio first')
    return w,h+actual-sh,d,r,sw,actual,yaw,pitch


def plate(ctx, program, key, shell, path):
    with Image.open(SCREENS/(path+'.png')) as source:
        image = source.convert('RGB')
    aspect = image.width/image.height
    w,h,d,r,sw,sh,yaw,pitch = dimensions(shell,aspect)
    if key=='tui':
        yaw = -yaw
    laptop = shell in ('macbook','windows')
    vertices,indices = model(shell,aspect)
    a,b = np.radians([yaw,pitch])
    rot = np.array([[1,0,0],[0,np.cos(b),-np.sin(b)],[0,np.sin(b),np.cos(b)]]) @ np.array(
        [[np.cos(a),0,np.sin(a)],[0,1,0],[-np.sin(a),0,np.cos(a)]])
    assert np.isclose(sw/sh,aspect)
    texture = ctx.texture(image.size,3,image.tobytes())
    texture.repeat_x = texture.repeat_y = False
    texture.build_mipmaps()
    texture.use(0)
    program['frame'] = (sw,sh,3 if laptop else 0)
    program['kind'] = list(PLATES).index(key)
    program['view'].write(rot.T.astype('f4').tobytes())
    eye = 5.6*w if laptop else 6*h
    program['eye'] = eye
    p = vertices[:,:3] @ rot.T
    projection = p[:,:2]*eye/(eye-p[:,2:])
    low,high = projection.min(axis=0),projection.max(axis=0)
    span = high-low
    # Keep all side buttons, keyboard corners and edge highlights.
    pixels = 2400/max(span)
    canvas = np.ceil(span*pixels+10).astype(int)
    program['center'] = tuple((high+low)/2)
    program['halfSize'] = tuple(canvas/(pixels*2))
    vbo,ibo = ctx.buffer(vertices),ctx.buffer(indices)
    vao = ctx.vertex_array(program,[(vbo,'3f 3f 1f','position','normal','material')],ibo)
    fb = ctx.simple_framebuffer(tuple(map(int,canvas)),components=4)
    fb.use()
    fb.clear()
    ctx.enable_only(gl.DEPTH_TEST)
    vao.render()
    plate = Image.frombytes('RGBA',fb.size,fb.read(components=4)).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
    plate.thumbnail((1500,1500),Image.Resampling.LANCZOS)
    plate.save(DEST/f'{key}.png')
    for obj in (fb,vao,vbo,ibo,texture):
        obj.release()
    print(key, image.size, '->', plate.size, flush=True)
    return dict(shell=shell,source=path,source_px=image.size,plate_px=plate.size,
                active_mm=[sw,sh],body_mm=[w,h,d],uv=[0,0,1,1])


def prepare_duo():
    # Use the linked master up to the first fully open hold. No closing frames.
    if not (DUO/'iphone-duo-alpha.mov').exists() or not (DUO/'iphone-duo.mp4').exists():
        subprocess.run([sys.executable,HERE/'render.py','--alpha'],check=True)
    hold = 4.0
    assert SHOT['open'][1] <= hold < SHOT['close'][0]
    cmd = [ffmpeg(),'-v','error','-y']
    subprocess.run([*cmd,'-i',DUO/'iphone-duo.mp4','-t',str(hold),'-an','-c:v','libx264',
                    '-crf','13','-pix_fmt','yuv420p',VIDEOS/'duo-opening.mp4'],check=True)
    subprocess.run([*cmd,'-ss',str(hold),'-i',DUO/'iphone-duo-alpha.mov',
                    '-frames:v','1','-pix_fmt','rgba',DEST/'duo-open.png'],check=True)


if __name__=='__main__':
    DEST.mkdir(exist_ok=True,parents=True)
    VIDEOS.mkdir(exist_ok=True,parents=True)
    ctx = gl.create_standalone_context(require=330)
    program = ctx.program(vertex_shader=(HERE/'platforms.vert').read_text('utf-8'),
                          fragment_shader=(HERE/'platforms.frag').read_text('utf-8'))
    manifest = {key:plate(ctx,program,key,*data) for key,data in PLATES.items()}
    (DEST/'models.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
    prepare_duo()
