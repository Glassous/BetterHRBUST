"""Decode both exports, verify the moving matte and save an inspection sheet."""
import json
from pathlib import Path
import re
import subprocess

import numpy as np
from PIL import Image

from render import SHOT, OUT, angle, ffmpeg, transform, ui_frame


def check_handoff(cmd, video):
    """Measure the compact sky/card boundary on opposite sides of the moving rim."""
    strip = Image.new('RGB', (4*320, 2*440))
    for row, direction in enumerate(('open', 'close')):
        start,end = SHOT[direction]
        frames = range(round(start*30), round(end*30))
        for col, target in enumerate((59,63,67,71)):
            frame = min(frames, key=lambda n: abs(180*angle(n/30)-target))
            raw = subprocess.check_output([*cmd, '-ss',str(frame/30), '-i',video,
                '-frames:v','1','-pix_fmt','rgb24','-f','rawvideo','-'])
            im = Image.frombytes('RGB',(1080,1920),raw)
            strip.paste(im.crop((0,218,1080,1703)).resize((320,440)),(col*320,row*440))
            gray = np.asarray(im.convert('L'),dtype=float)
            b,_,(pan,dy),scale = transform(frame/30)
            right,width,height = ui_frame(b)
            y = round(960+scale*((460/678-.5)*height-dy))
            edges = []
            # Columns 82 and 313 avoid the header's rounded corners and
            # sit on different pieces of glass throughout the test window.
            for u in (82,313):
                x = round(540+scale*(pan+right-width*(466-u)/951))
                profile = gray[y-32:y+32,x-6:x+7].mean(axis=1)
                if profile[-6:].mean()-profile[:6].mean() < 80:
                    raise ValueError(f'No dashboard boundary at frame {frame}, x={x}')
                edges.append(y-32+int(np.argmax(profile > (profile[:6].mean()+profile[-6:].mean())/2)))
            print(f'{direction} frame {frame} ({target} deg): y={edges}')
            if abs(edges[0]-edges[1]) > 3:
                raise ValueError('Cover and right display have lost vertical registration')
    strip.save(OUT/'iphone-duo-handoff.jpg',quality=95)


def check():
    encoder = Path(ffmpeg())
    probe = encoder.with_name('ffprobe' + encoder.suffix)
    mp4 = OUT / 'iphone-duo.mp4'
    mov = OUT / 'iphone-duo-alpha.mov'
    for path, codec, rate in [(mp4, 'h264', 30), (mov, 'prores', 60)]:
        streams = json.loads(subprocess.check_output([
            probe, '-v', 'error', '-show_streams', '-of', 'json', path
        ]))['streams']
        stream, = streams
        actual = tuple(stream[k] for k in ('codec_name', 'width', 'height', 'avg_frame_rate', 'nb_frames'))
        expected = (codec, 1080, 1920, f'{rate}/1', str(round(SHOT['duration']*rate)))
        if actual != expected or stream['color_space'] != 'bt709':
            raise ValueError(f'Unexpected stream in {path}: {actual}')
        if path == mov and (stream['profile'] != '4444' or not stream['pix_fmt'].startswith('yuva444')):
            raise ValueError('Expected ProRes 4444 with alpha')
        print(path.name, actual, stream['pix_fmt'])

    cmd = [encoder, '-v', 'error', '-xerror', '-y']
    data = subprocess.check_output([*cmd, '-i', mov, '-vf',
        'alphaextract,bbox=min_val=8,metadata=mode=print:file=-', '-f', 'null', '-'], text=True)
    for field, size in [('x1',1080),('x2',1080),('y1',1920),('y2',1920)]:
        values = [int(v) for v in re.findall(r'lavfi\.bbox\.' + field + r'=(\d+)', data)]
        if len(values) != round(SHOT['duration']*60) or min(values) <= 0 or max(values) >= size-1:
            raise ValueError(f'Missing or clipped device, check {field}')
        print(f'{field}: {min(values)} .. {max(values)}')

    frames = 15
    sheet = OUT / 'iphone-duo-review.jpg'
    subprocess.run([*cmd, '-i', mp4, '-vf',
        f"fps={frames}/{SHOT['duration']},scale=300:-2,tile=5x3",
        '-frames:v', '1', '-q:v', '1', sheet],check=True)
    print(sheet)
    check_handoff(cmd, mp4)


if __name__ == '__main__':
    check()
