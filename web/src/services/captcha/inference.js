/**
 * 内嵌验证码识别器的前向推理（零依赖）。
 *
 * 模型是一个声明式层列表（shared/captcha-cnn-v1.json），这里按 schema 解释执行，
 * 不针对具体网络写死形状。Go / Kotlin 端按同一套语义实现，黄金向量测试保证三端一致。
 *
 * 量化约定：权重 int8 对称量化，w = q * scale；bias 不量化，保持 float。
 * 因此每层输出 = Σ(q_i · x_i) · scale + bias，累加用 double 避免精度损失。
 * 激活布局：(C, H, W) 行主序展平成一维 Float32Array，与训练侧 numpy 的 (C,H,W) 一致。
 */

/** 把 base64 解成 Int8Array（浏览器与 Node 16+ 都有全局 atob） */
export function decodeInt8(b64) {
  const bin = atob(b64);
  const u8 = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) u8[i] = bin.charCodeAt(i);
  return new Int8Array(u8.buffer);
}

function expectedWeightLength(layer) {
  if (layer.type === 'conv') return layer.in * layer.out * layer.k * layer.k;
  if (layer.type === 'fc') return layer.in * layer.out;
  if (layer.type === 'heads') return layer.in * layer.count * layer.out;
  return 0;
}

function expectedBiasLength(layer) {
  if (layer.type === 'conv' || layer.type === 'fc') return layer.out;
  if (layer.type === 'heads') return layer.count * layer.out;
  return 0;
}

/** bias 在 schema 里统一是一维；若遇到嵌套数组（旧导出 (K,cout) 形状）按行展平 */
function flattenBias(raw, expected, type) {
  const flat = [];
  const walk = (v) => {
    if (Array.isArray(v)) v.forEach(walk);
    else flat.push(Number(v));
  };
  walk(raw);
  if (flat.length !== expected) throw new Error(`${type} bias 长度不符：${flat.length} != ${expected}`);
  const b = Float32Array.from(flat);
  if (b.some(Number.isNaN)) throw new Error(`${type} bias 含非数值`);
  return b;
}

/**
 * 加载模型 JSON，预解码所有 base64 权重为 Int8Array 并校验长度。
 * @param {object} model
 * @returns {object} 带已解码权重的模型
 */
export function prepareModel(model) {
  if (!model || model.version !== 1) throw new Error('验证码识别模型版本不支持');
  const layers = model.layers.map((layer) => {
    const n = expectedWeightLength(layer);
    if (n === 0) return { ...layer };
    const w = decodeInt8(layer.w_b64);
    if (w.length !== n) throw new Error(`${layer.type} 权重长度不符：${w.length} != ${n}`);
    const b = flattenBias(layer.b, expectedBiasLength(layer), layer.type);
    return { ...layer, w, b };
  });
  return { ...model, layers };
}

/** valid 填充的 k×k 卷积 + ReLU。x: Float32Array(C_in*H*W) */
function convRelu(x, Cin, H, W, layer) {
  const { out: Cout, k, w, b, scale } = layer;
  const OH = H - k + 1;
  const OW = W - k + 1;
  const y = new Float32Array(Cout * OH * OW);
  for (let co = 0; co < Cout; co += 1) {
    const bias = b[co];
    const wBase = co * Cin * k * k;
    for (let oy = 0; oy < OH; oy += 1) {
      for (let ox = 0; ox < OW; ox += 1) {
        // 权重按 (co, ci, ky, kx) 行主序排列，与 numpy reshape(coat, -1) 一致
        let acc = 0;
        let wi = wBase;
        for (let ci = 0; ci < Cin; ci += 1) {
          const xBase = ci * H * W + oy * W + ox;
          for (let ky = 0; ky < k; ky += 1) {
            const xr = xBase + ky * W;
            for (let kx = 0; kx < k; kx += 1) {
              acc += w[wi] * x[xr + kx];
              wi += 1;
            }
          }
        }
        const v = acc * scale + bias;
        y[co * OH * OW + oy * OW + ox] = v > 0 ? v : 0;
      }
    }
  }
  return { data: y, C: Cout, H: OH, W: OW };
}

/** k×k 最大池化（stride = k）。奇数维度向下取整。 */
function maxPool(x, C, H, W, k) {
  const OH = Math.floor(H / k);
  const OW = Math.floor(W / k);
  const y = new Float32Array(C * OH * OW);
  for (let c = 0; c < C; c += 1) {
    for (let oy = 0; oy < OH; oy += 1) {
      for (let ox = 0; ox < OW; ox += 1) {
        let m = -Infinity;
        for (let ky = 0; ky < k; ky += 1) {
          const xr = c * H * W + (oy * k + ky) * W + ox * k;
          for (let kx = 0; kx < k; kx += 1) {
            const v = x[xr + kx];
            if (v > m) m = v;
          }
        }
        y[c * OH * OW + oy * OW + ox] = m;
      }
    }
  }
  return { data: y, C, H: OH, W: OW };
}

/** 全连接 + 可选 ReLU。权重按 (in, out) 行主序。 */
function dense(x, cin, cout, w, b, scale, relu) {
  const y = new Float32Array(cout);
  for (let o = 0; o < cout; o += 1) {
    let acc = 0;
    for (let i = 0; i < cin; i += 1) acc += w[i * cout + o] * x[i];
    const v = acc * scale + b[o];
    y[o] = relu && v < 0 ? 0 : v;
  }
  return y;
}

function softmax(l) {
  let mx = -Infinity;
  for (let i = 0; i < l.length; i += 1) if (l[i] > mx) mx = l[i];
  const p = new Float32Array(l.length);
  let sum = 0;
  for (let i = 0; i < l.length; i += 1) { p[i] = Math.exp(l[i] - mx); sum += p[i]; }
  for (let i = 0; i < l.length; i += 1) p[i] /= sum;
  return p;
}

/**
 * 跑前向。x: Float32Array(width*height)，已按 (255-L)/255 归一化（墨迹为高值）。
 * @returns {{probs: Float32Array[]}} 每个头一组 softmax 概率，长度 = classes
 */
export function forward(model, x) {
  const { width, height } = model.input;
  if (x.length !== width * height) throw new Error(`输入长度不符：${x.length} != ${width * height}`);
  let t = { data: x, C: 1, H: height, W: width };
  let flat = null;
  for (const layer of model.layers) {
    if (layer.type === 'conv') {
      t = convRelu(t.data, t.C, t.H, t.W, layer);
    } else if (layer.type === 'pool') {
      t = maxPool(t.data, t.C, t.H, t.W, layer.k);
    } else if (layer.type === 'fc') {
      if (flat === null) flat = t.data;
      flat = dense(flat, layer.in, layer.out, layer.w, layer.b, layer.scale, !!layer.relu);
    } else if (layer.type === 'heads') {
      const { in: cin, count, out: cout, w, b, scale } = layer;
      const probs = [];
      for (let h = 0; h < count; h += 1) {
        // 每个头的权重是 (in, out) 切片：w[i*count*cout + h*cout + o]
        const l = new Float32Array(cout);
        for (let o = 0; o < cout; o += 1) {
          let acc = 0;
          for (let i = 0; i < cin; i += 1) acc += w[i * count * cout + h * cout + o] * flat[i];
          l[o] = acc * scale + b[h * cout + o];
        }
        probs.push(softmax(l));
      }
      return { probs };
    }
  }
  throw new Error('模型缺少 heads 层');
}

/**
 * 从概率取识别结果。
 * @returns {{code: string, confidence: number}} 任一头低于 minConfidence 时 code 为空串
 */
export function decodeResult(probs, classes, minConfidence = 0.6) {
  let code = '';
  let confidence = 1;
  for (const p of probs) {
    let best = 0;
    for (let i = 1; i < p.length; i += 1) if (p[i] > p[best]) best = i;
    if (p[best] < minConfidence) return { code: '', confidence: p[best] };
    code += classes[best];
    confidence = Math.min(confidence, p[best]);
  }
  return { code, confidence };
}
