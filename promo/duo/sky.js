// Winter 01:00 palette and geometry from iOS ScenicLandscapeView.swift.
// Draw in points. Seeds stay fixed while the header changes its aspect ratio.
function drawSky(canvas, w, h, bleed=0) {
  const ratio = devicePixelRatio
  canvas.width = Math.round((w+bleed) * ratio)
  canvas.height = Math.round(h * ratio)
  const c = canvas.getContext('2d')
  c.scale(ratio, ratio)
  c.translate(bleed,0)
  const rand = seed => {
    const x = Math.sin(seed * 12.9898 + 78.233) * 43758.5453
    return x - Math.floor(x)
  }
  function gradient(x, y, x1, y1, stops) {
    const g = c.createLinearGradient(x, y, x1, y1)
    for (const [at, color] of stops) g.addColorStop(at, color)
    return g
  }
  function rect(x, y, width, height, color) {
    c.fillStyle = color
    c.fillRect(x, y, width, height)
  }
  function oval(x, y, r, color, ry = r) {
    c.fillStyle = color
    c.beginPath()
    c.ellipse(x, y, r, ry, 0, 0, 2 * Math.PI)
    c.fill()
  }
  function shape(path, color) {
    c.fillStyle = color
    c.fill(new Path2D(path))
  }
  rect(-bleed, 0, w+bleed, h, gradient(0, 0, 0, h, [[0,'#14213d'], [.42,'#2e3d69'], [.76,'#7075a3'], [1,'#121f38']]))
  for (let i=0; i<55; i++) {
    oval(-rand(13*i+3)*bleed,rand(19*i+1)*h*.48,1.3,`rgba(255,255,255,${Math.min(.5,bleed/200)})`)
  }
  for (let i = 0; i < 78; ++i) {
    oval(rand(17*i+3)*w, rand(31*i+7)*h*.56, .6+rand(13*i+11)*1.3,
      `rgba(255,255,255,${.35+.55*rand(23*i+5)})`)
  }
  for (let i = 0; i < 5; ++i) {
    oval((.12+.22*i)*w, (.2+.07*rand(i*19+2))*h, w*(.09+.05*rand(i*7+1)), '#ffffff0f', 5+4*rand(i*11+4))
  }
  const x = w*.72, y = h*.26, r = Math.min(w,h)*.24
  const glow = c.createRadialGradient(x,y,2,x,y,r)
  glow.addColorStop(0,'#f5f2d96b')
  glow.addColorStop(1,'#f5f2d900')
  oval(x,y,r,glow)
  oval(x,y,15,'#f5f2d9eb')
  for (let j = 0; j < 3; ++j) {
    c.beginPath()
    c.moveTo(-bleed,h)
    for (let i = -Math.ceil(48*bleed/w); i <= 48; ++i) {
      const u = i/48
      const wave = .032*Math.sin(u*11+j*1.9)+.015*Math.sin(u*27+j*2.7)
      c.lineTo(u*w, h*(.54+j*.055-Math.abs(u-.55)*.126+wave))
    }
    c.lineTo(w,h)
    c.fillStyle = gradient(0,.45*h,0,h,[[0,['#43507b','#414d70','#2c3b5c'][j]],[1,'#121f38']])
    c.fill()
  }
  rect(-bleed,.67*h,w+bleed,h*.33,gradient(0,.67*h,0,h,[[0,'#9498baa6'],[.5,'#2e3d69bf'],[1,'#121f38']]))
  for (let i = 0; i < 28; ++i) {
    rect(x+(rand(19*i+9)-.5)*w*.34, h*(.67+rand(29*i+4)*.2376),6+rand(13*i+3)*18,1,'#f5f2d947')
  }
  const floor = .675*h, unit = Math.min(w/96,h/60)
  c.save()
  c.translate(.14*w, floor)
  c.scale(unit,unit)
  for (let i = 0; i < 8; ++i) {
    const tall = i===3 ? 8.5 : 3+(i*3+1)%4
    rect(4.2*i,-tall,3.8,tall,'#1d2b4cd9')
    for (let row=1; row<Math.floor(tall); ++row) {
      for (let col=0; col<3; ++col) rect(4.2*i+.45+col*1.05,-row,.45,.5,'#ffd994ba')
    }
  }
  shape('M12.4 -8.5 L14.5 -11.2 L16.6 -8.5Z','#1d2b4cd9')
  c.restore()
  c.save()
  c.translate(-bleed,0)
  c.scale(w+bleed,h)
  shape('M0 .64 Q.24 .68 .44 .78 L0 1Z','#243451')
  shape('M1 .63 Q.82 .66 .64 .77 L1 1Z','#202e46')
  c.restore()
  c.save()
  c.translate(.82*w,.71*h)
  rect(-17,-22,34,22,'#5c3b2e')
  shape('M-22 -20 L0 -35 L22 -20Z','#e6f2ff')
  c.beginPath()
  c.roundRect(-5,-15,10,9,2)
  c.fillStyle = '#ffd673'
  c.fill()
  c.restore()
  for (let i=0; i<42; ++i) {
    oval(rand(41*i+9)*w,rand(53*i+17)*h*.82,1+rand(11*i+2)*2,`rgba(255,255,255,${.25+rand(7*i+5)*.45})`)
  }
  rect(-bleed,0,w+bleed,h,gradient(0,0,w,0,[[0,'#121f389e'],[.5,'#121f3842'],[1,'#121f3800']]))
  rect(-bleed,0,w+bleed,h,gradient(0,0,0,h,[[.5,'#121f3800'],[1,'#121f38c2']]))
}
