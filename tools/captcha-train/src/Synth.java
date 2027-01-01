import com.octo.captcha.CaptchaException;
import com.octo.captcha.component.image.backgroundgenerator.BackgroundGenerator;
import com.octo.captcha.component.image.backgroundgenerator.GradientBackgroundGenerator;
import com.octo.captcha.component.image.fontgenerator.FontGenerator;
import com.octo.captcha.component.image.fontgenerator.RandomFontGenerator;
import com.octo.captcha.component.image.textpaster.SimpleTextPaster;
import com.octo.captcha.component.image.textpaster.TextPaster;
import com.octo.captcha.component.image.wordtoimage.ComposedWordToImage;
import com.octo.captcha.component.image.wordtoimage.WordToImage;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * 用教务服务端同一套 jcaptcha 组件渲染 4 位数字登录验证码，作为识别器的训练数据。
 *
 * 复现的组件链（与登录页 <img id="jcaptcha"> 对应的 jcaptcha 配置一致）：
 *   ComposedWordToImage(RandomFontGenerator, GradientBackgroundGenerator, RandomTextPaster)
 *   + RandomWordGenerator("0123456789")
 *
 * 不经过 GimpyFactory：它在静态初始化里 Class.forName 一个 JDK 1.4 的内部 JPEG 类
 * （com.sun.image.codec.jpeg.ImageFormatException），现代 JDK 早已删除。而 GimpyFactory
 * 本身只是 wordGenerator.getWord() + wordToImage.getImage(word) 的薄包装，这里直接调用。
 *
 * 关键行为（均来自 jcaptcha 1.0 jar 的字节码，不是 GitHub master 的源码）：
 *   - AbstractWordToImage.getAttributedString 对每个字符单独调 getFont()：逐字符随机字体 + 样式 + 字号
 *   - RandomFontGenerator.applyStyle 无条件随机 PLAIN/ITALIC/BOLD/ITALIC|BOLD
 *   - SimpleTextPaster：kerning 硬编码 2px，起点固定 moveTo(width/20, height/2) = (4, 12.5)，字符紧排
 *     —— 这是教务实际用的 paster。判据：真实 49 张样本的墨迹起点 x0 均值 4.8 ≈ 4、总宽 33px（紧排）；
 *        若用 RandomTextPaster（kerning 20 + 随机落点），合成样本总宽会到 59px 且起点离散，与真实不符
 *   - GradientBackgroundGenerator 画一条左下→右上的对角渐变；W=80 ≫ H=25 所以视觉上近乎水平
 *
 * 用法见 README。所有可调参数都是命令行开关，默认值由 calibrate.py 从真实样本反推后回填。
 */
public final class Synth {

    private static final AtomicInteger COUNTER = new AtomicInteger();

    private Synth() {}

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        Options opt = Options.parse(args);

        Font[] fonts = filterFonts(loadFonts(opt.fontDir, opt.includeSystemFonts), opt.width, opt.height);
        System.out.println("fonts: " + fonts.length
                + (opt.fontDir.isEmpty() ? " (system)" : " from " + opt.fontDir + (opt.includeSystemFonts ? " + system" : ""))
                + " after sanity filter");
        FontGenerator fontGen = new RandomFontGenerator(opt.fontMin, opt.fontMax, fonts);
        TextPaster paster = new SimpleTextPaster(4, 4, new Color(opt.textColor));

        Path outDir = Paths.get(opt.outDir);
        Files.createDirectories(outDir);
        Path sidecar = outDir.resolve(opt.sidecarName);

        if (opt.count <= 0) {
            System.out.println("nothing to do (count=" + opt.count + ")");
            return;
        }
        ExecutorService pool = Executors.newFixedThreadPool(opt.threads);
        List<Future<?>> futures = new ArrayList<>();
        int perThread = Math.max(1, opt.count / opt.threads);
        for (int t = 0; t < opt.threads; t++) {
            int n = (t == opt.threads - 1) ? opt.count - perThread * (opt.threads - 1) : perThread;
            futures.add(pool.submit((Callable<Void>) () -> {
                renderBatch(fontGen, paster, outDir, sidecar, n, opt);
                return null;
            }));
        }
        for (Future<?> f : futures) f.get();
        pool.shutdown();
        System.out.println("done " + COUNTER.get() + " -> " + outDir);
    }

    /**
     * 字体自检：每个字体试渲染 0-9，任一数字墨迹为 0、宽高异常、超出画布、或任意两个数字
     * 渲染完全一致（如符号/缺字方框字体）时剔除；并按字体名去重。
     */
    static Font[] filterFonts(Font[] in, int width, int height) {
        List<Font> out = new ArrayList<>();
        java.util.Set<String> seenNames = new java.util.HashSet<>();
        for (Font f : in) {
            if (!seenNames.add(f.getFontName())) continue;
            if (f.canDisplayUpTo("0123456789") >= 0) continue;
            boolean ok = true;
            java.util.Set<String> glyphHashes = new java.util.HashSet<>();
            for (char d : "0123456789".toCharArray()) {
                BufferedImage probe = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = probe.createGraphics();
                g.setColor(Color.WHITE); g.fillRect(0, 0, width, height);
                g.setColor(Color.BLACK);
                g.setFont(f.deriveFont(Font.PLAIN, 14f));
                g.drawString(String.valueOf(d), 2, height - 6);
                g.dispose();
                int minX = width, maxX = -1, minY = height, maxY = -1, ink = 0;
                StringBuilder sig = new StringBuilder();
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                    if ((probe.getRGB(x, y) & 0xFF) < 128) {
                        ink++; minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                        minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                        sig.append(x).append(',').append(y).append(';');
                    }
                }
                if (ink < 6 || maxX - minX + 1 > 20 || maxY - minY + 1 > height - 4) { ok = false; break; }
                if (!glyphHashes.add(sig.toString())) { ok = false; break; }
            }
            if (ok) out.add(f);
        }
        return out.toArray(new Font[0]);
    }

    /**
     * 加载字体。支持逗号分隔的多个 TTF/OTF 目录，并可叠加系统字体。
     */
    static Font[] loadFonts(String dirList, boolean includeSystem) throws IOException {
        List<Font> out = new ArrayList<>();
        if (dirList.isEmpty() || includeSystem) {
            for (Font f : GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts()) {
                out.add(f);
            }
        }
        if (!dirList.isEmpty()) {
            for (String rawDir : dirList.split(",")) {
                String dir = rawDir.trim();
                if (dir.isEmpty()) continue;
                try (var stream = Files.list(Paths.get(dir))) {
                    for (Path p : stream.filter(p -> {
                        String n = p.getFileName().toString().toLowerCase();
                        return n.endsWith(".ttf") || n.endsWith(".otf");
                    }).sorted().toList()) {
                        try (InputStream in = Files.newInputStream(p)) {
                            out.add(Font.createFont(Font.TRUETYPE_FONT, in));
                        } catch (FontFormatException e) {
                            System.err.println("skip bad font " + p + ": " + e.getMessage());
                        }
                    }
                }
            }
        }
        return out.toArray(new Font[0]);
    }

    private static void renderBatch(FontGenerator fontGen, TextPaster paster, Path outDir, Path sidecar, int n, Options opt) throws IOException {
        // 每张图的背景色和 JPEG 质量独立随机，防止模型过拟合固定的渐变斜率或量化表
        Random rng = (opt.rngSeed == 0) ? new Random() : new Random(opt.rngSeed * 7919L + Thread.currentThread().getId());
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String word = newWord(rng);
            int bgA = jitter(opt.bgFirst, opt.bgJitter, rng);
            int bgB = jitter(opt.bgSecond, opt.bgJitter, rng);
            float quality = opt.jpegMin + rng.nextFloat() * (opt.jpegMax - opt.jpegMin);
            BackgroundGenerator bg = new GradientBackgroundGenerator(opt.width, opt.height, new Color(bgA), new Color(bgB));
            WordToImage wti = new ComposedWordToImage(fontGen, bg, paster);
            BufferedImage img;
            try {
                img = wti.getImage(word);
            } catch (CaptchaException e) {
                continue; // "word too wide/tall"：服务端同样会拒掉这种组合
            }
            int idx = COUNTER.incrementAndGet();
            // 序号在前：字典序排列时标签均匀分布，避免按文件名排序切片造成类别缺失
            Path file = outDir.resolve(String.format("%06d_%s.jpg", idx, word));
            writeJpeg(img, file, quality);
            lines.add(idx + "\t" + word + "\t" + quality);
        }
        synchronized (sidecar) {
            Files.write(sidecar, lines, StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        }
    }

    /** 对一个灰度/RGB 颜色通道整体加减抖动，夹到 [0,255]。 */
    private static int jitter(int rgb, int amount, Random rng) {
        int delta = rng.nextInt(2 * amount + 1) - amount;
        int r = Math.max(0, Math.min(255, ((rgb >> 16) & 0xFF) + delta));
        int g = Math.max(0, Math.min(255, ((rgb >> 8) & 0xFF) + delta));
        int b = Math.max(0, Math.min(255, (rgb & 0xFF) + delta));
        return (r << 16) | (g << 8) | b;
    }

    private static String newWord(Random r) {
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) sb.append((char) ('0' + r.nextInt(10)));
        return sb.toString();
    }

    /** 用指定质量写 JPEG（基线，与教务响应头 image/jpeg 一致） */
    static void writeJpeg(BufferedImage img, Path file, float quality) throws IOException {
        BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(img, 0, 0, null);
        g.dispose();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam p = writer.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(quality);
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(file.toFile())) {
            writer.setOutput(ios);
            writer.write(null, new IIOImage(rgb, null, null), p);
        } finally {
            writer.dispose();
        }
    }

    static final class Options {
        int width = 80, height = 25, count = 200, threads = Runtime.getRuntime().availableProcessors();
        // 字号 9-18：真实样本单字高度 5-13px，12-16 覆盖不到小字和触顶大字（见 README）
        int fontMin = 9, fontMax = 18;
        // 渐变两端色对应 jcaptcha Color.WHITE -> Color.GRAY（真实样本左 250 / 右 136）；每张图再加 ±bgJitter 抖动
        int bgFirst = 0xFFFFFF, bgSecond = 0x808080, bgJitter = 10;
        int textColor = 0x000000;
        float jpegMin = 0.65f, jpegMax = 0.85f;
        long rngSeed = 0;
        String outDir = "build/synth-probe", sidecarName = "labels.tsv";
        String fontDir = "";
        boolean includeSystemFonts = false;

        static Options parse(String[] args) {
            Options o = new Options();
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                switch (a) {
                    case "--count": o.count = Integer.parseInt(args[++i]); break;
                    case "--out": o.outDir = args[++i]; break;
                    case "--font-min": o.fontMin = Integer.parseInt(args[++i]); break;
                    case "--font-max": o.fontMax = Integer.parseInt(args[++i]); break;
                    case "--bg-first": o.bgFirst = (int) Long.parseLong(args[++i].replaceFirst("^#", ""), 16); break;
                    case "--bg-second": o.bgSecond = (int) Long.parseLong(args[++i].replaceFirst("^#", ""), 16); break;
                    case "--bg-jitter": o.bgJitter = Integer.parseInt(args[++i]); break;
                    case "--text-color": o.textColor = (int) Long.parseLong(args[++i].replaceFirst("^#", ""), 16); break;
                    case "--jpeg-min": o.jpegMin = Float.parseFloat(args[++i]); break;
                    case "--jpeg-max": o.jpegMax = Float.parseFloat(args[++i]); break;
                    case "--jpeg-quality": float q = Float.parseFloat(args[++i]); o.jpegMin = q; o.jpegMax = q; break;
                    case "--seed": o.rngSeed = Long.parseLong(args[++i]); break;
                    case "--threads": o.threads = Integer.parseInt(args[++i]); break;
                    case "--font-dir": o.fontDir = args[++i]; break;
                    case "--include-system-fonts": o.includeSystemFonts = true; break;
                    default: throw new IllegalArgumentException("unknown arg " + a);
                }
            }
            return o;
        }
    }
}
