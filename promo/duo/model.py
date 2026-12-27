"""Foldable device in mm. +Z faces the viewer, +Y is up in model space."""
import numpy as np

HALF, TOP, BEND = 82.3, 58.9, .707


def build_mesh(assemble):
    vertices, indices = [], []

    def grid(rows, material):
        start = len(vertices)
        count = len(rows[0])
        for i, row in enumerate(rows):
            for j, point in enumerate(row):
                vertices.append((*point, material))
                if i and j:
                    k = start + i * count + j
                    indices.extend([k-count-1, k-count, k, k, k-1, k-count-1])

    def slab(x0, x1, y0, y1, bottom, top, radii, bevel, material, axis='z', steps=8):
        # Rounded perimeter swept around a quarter-circle bevel at both rims.
        rings = []
        profile = [(bottom+bevel,t) for t in np.linspace(-np.pi/2,0,steps+1)]
        profile += [(top-bevel,t) for t in np.linspace(0,np.pi/2,steps+1)]
        for z, theta in profile:
            ct, st = np.cos(theta), np.sin(theta)
            ring = []
            for i, (sx, sy) in enumerate([(1,1),(-1,1),(-1,-1),(1,-1)]):
                r = radii[0 if sx < 0 else 1]
                cx = (x1 if sx > 0 else x0) - sx*r
                cy = (y1 if sy > 0 else y0) - sy*r
                for a in np.linspace(i*np.pi/2, (i+1)*np.pi/2, steps*4+1):
                    dx, dy = np.cos(a), np.sin(a)
                    radius = r-bevel*(1-ct)
                    pos = (cx+radius*dx, cy+radius*dy, z+bevel*st)
                    normal = (dx*ct, dy*ct, st)
                    order = {'z':(0,1,2), 'x':(2,1,0), 'y':(0,2,1)}[axis]
                    ring.append(tuple(v[k] for v in (pos,normal) for k in order))
            rings.append(ring+[ring[0]])
        grid(rings,material)
        for ring in (rings[0],rings[-1]):
            grid([ring, [ring[0]]*len(ring)],material)

    assemble(grid, slab)
    return np.asarray(vertices,'f4'),np.asarray(indices,'i4')


def assemble_duo(grid, slab):
    for side in (-1,1):
        l,r = sorted([side*.78, side*HALF])
        edges = (12.5,1.05) if side < 0 else (1.05,12.5)
        slab(l,r,-TOP,TOP,-5.07,-.16,edges,.88,0)
        slab(l+.49,r-.49,-TOP+.5,TOP-.5,-5.2,-4.86,
             tuple(k-.48 for k in edges),.14,2 if side < 0 else 3)
    # Touch ID, camera control, volume up/down, and the action button.
    for y,length in [(18,15),(-29,14)]:
        slab(-3.96,-1.3,y-length/2,y+length/2,82.08,82.72,(1.32,1.32),.22,4,'x')
    for x in (23,36,57):
        slab(x-5.6,x+5.6,-3.83,-1.43,58.65,59.44,(1.2,1.2),.25,4,'y')
    # Dual camera plateau and rings peek out behind the rear shell at oblique angles.
    slab(19,80,32,56,-7.4,-5.0,(12,12),1.0,3)
    for x in (48,68):
        for r,z,mat in [(9.45,-8.75,0),(8.55,-8.91,5)]:
            slab(x-r,x+r,44-r,44+r,z,-7.25,(r,r),.25,mat)

    # Continuous OLED strip. Extra vertices across the flexure preserve arc length.
    xs = [-81.66, *np.linspace(-BEND,BEND,49),81.66]
    grid([[(x,y,0,0,0,1) for x in xs] for y in (-58.26,58.26)],1)
    # Retracting spine and end caps, bent independently of the screen in the vertex shader.
    xs = np.linspace(-.83,.83,49)
    grid([[(x,y,-5,0,0,-1) for x in xs] for y in (-58.5,58.5)],6)
    for side in (-1,1):
        grid([[(x,58.51*side,z,0,side,0) for x in xs] for z in (-5.,-.06)],6)


def mesh():
    return build_mesh(assemble_duo)
