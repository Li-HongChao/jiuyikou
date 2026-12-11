package com.jiuyikou.common;

import net.coobird.thumbnailator.Thumbnails;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 餐食图片压缩：长边压到 1280、统一转 JPEG。
 *
 * 为什么压：手机直出 3MB 在弱网上传要十几秒，失败一次就多烧一次模型调用；
 * 同一份字节既喂模型又存 OSS，只压一次。
 *
 * 三个坑都在这里处理：
 * 一、手机竖拍图带 EXIF orientation，直接解出来是躺着的，模型会认错角度；
 * 二、PNG 透明区转 JPEG 会变黑底，先铺白再画；
 * 三、压完还超过 500KB 的极端纹理图，再降一档质量重压。
 */
public final class ImageCompressor {

    /** 长边上限：再大对识别没帮助，只会多烧 token */
    public static final int MAX_EDGE = 1280;

    /** 默认 JPEG 质量 */
    private static final double QUALITY = 0.82;

    /** 压完的体积兜底线，超了就降质量重来一次 */
    private static final int TARGET_BYTES = 500 * 1024;

    private ImageCompressor() {
    }

    /**
     * @param data  压缩后的 JPEG 字节
     * @param width 压缩后宽
     * @param height 压缩后高
     * @param originalBytes 原始体积，用于打日志对比
     */
    public record Result(byte[] data, int width, int height, long originalBytes) {
    }

    public static Result compress(byte[] raw) throws IOException {
        BufferedImage src = readWithOrientation(raw);
        int sw = src.getWidth();
        int sh = src.getHeight();
        if (sw <= 0 || sh <= 0) {
            throw new IOException("图片尺寸异常");
        }

        double scale = Math.min(1.0, (double) MAX_EDGE / Math.max(sw, sh));
        int tw = Math.max(1, (int) Math.round(sw * scale));
        int th = Math.max(1, (int) Math.round(sh * scale));

        // 统一画到 RGB 画布上：透明像素由白底接管，避免 JPEG 里变黑
        BufferedImage out = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, tw, th);
        g.drawImage(src, 0, 0, tw, th, null);
        g.dispose();

        byte[] data = writeJpeg(out, QUALITY);
        if (data.length > TARGET_BYTES) {
            data = writeJpeg(out, 0.7);
        }
        return new Result(data, tw, th, raw.length);
    }

    /**
     * 读出方向已纠正的图。
     * Thumbnailator 的 EXIF 纠正只对 File 源生效，所以先落一个临时文件，读完立刻删。
     */
    private static BufferedImage readWithOrientation(byte[] raw) throws IOException {
        Path tmp = Files.createTempFile("meal-src-", ".img");
        try {
            Files.write(tmp, raw);
            try {
                return Thumbnails.of(tmp.toFile())
                        .useExifOrientation(true)
                        .scale(1.0)
                        .asBufferedImage();
            } catch (Exception e) {
                // WebP 等 ImageIO 没装解码器的格式，交给上层回退原图
                try (InputStream in = new ByteArrayInputStream(raw)) {
                    BufferedImage img = ImageIO.read(in);
                    if (img == null) {
                        throw new IOException("不支持的图片格式", e);
                    }
                    return img;
                }
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static byte[] writeJpeg(BufferedImage img, double quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality((float) quality);

        ByteArrayOutputStream bos = new ByteArrayOutputStream(320 * 1024);
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
            writer.setOutput(ios);
            writer.write(null, new IIOImage(img, null, null), param);
        } finally {
            writer.dispose();
        }
        return bos.toByteArray();
    }
}