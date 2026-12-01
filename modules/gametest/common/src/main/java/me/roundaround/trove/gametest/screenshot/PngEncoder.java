package me.roundaround.trove.gametest.screenshot;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * Encodes ARGB pixels as an opaque 8-bit RGB PNG, in memory. Pure Java so it runs off the render
 * thread and needs neither a native image nor AWT; alpha is dropped because framebuffer alpha carries
 * no meaning in a screenshot.
 */
public final class PngEncoder {
  private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

  private PngEncoder() {
  }

  public static byte[] encodeRgb(int[] argb, int width, int height) {
    if (width <= 0 || height <= 0 || argb.length < width * height) {
      throw new IllegalArgumentException("bad image size " + width + "x" + height + " for " + argb.length + " pixels");
    }
    byte[] raw = new byte[height * (1 + width * 3)];
    int out = 0;
    for (int y = 0; y < height; y++) {
      raw[out++] = 0;
      int row = y * width;
      for (int x = 0; x < width; x++) {
        int pixel = argb[row + x];
        raw[out++] = (byte) (pixel >>> 16);
        raw[out++] = (byte) (pixel >>> 8);
        raw[out++] = (byte) pixel;
      }
    }

    ByteArrayOutputStream png = new ByteArrayOutputStream(raw.length / 4 + 64);
    png.writeBytes(SIGNATURE);

    byte[] header = new byte[13];
    putInt(header, 0, width);
    putInt(header, 4, height);
    header[8] = 8;
    header[9] = 2;
    writeChunk(png, "IHDR", header, header.length);

    Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
    try {
      deflater.setInput(raw);
      deflater.finish();
      ByteArrayOutputStream compressed = new ByteArrayOutputStream(raw.length / 4 + 64);
      byte[] buffer = new byte[64 * 1024];
      while (!deflater.finished()) {
        int length = deflater.deflate(buffer);
        compressed.write(buffer, 0, length);
      }
      byte[] data = compressed.toByteArray();
      writeChunk(png, "IDAT", data, data.length);
    } finally {
      deflater.end();
    }

    writeChunk(png, "IEND", new byte[0], 0);
    return png.toByteArray();
  }

  private static void writeChunk(ByteArrayOutputStream png, String type, byte[] data, int length) {
    byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
    byte[] lengthBytes = new byte[4];
    putInt(lengthBytes, 0, length);
    png.writeBytes(lengthBytes);
    png.writeBytes(typeBytes);
    png.write(data, 0, length);
    CRC32 crc = new CRC32();
    crc.update(typeBytes);
    crc.update(data, 0, length);
    byte[] crcBytes = new byte[4];
    putInt(crcBytes, 0, (int) crc.getValue());
    png.writeBytes(crcBytes);
  }

  private static void putInt(byte[] target, int offset, int value) {
    target[offset] = (byte) (value >>> 24);
    target[offset + 1] = (byte) (value >>> 16);
    target[offset + 2] = (byte) (value >>> 8);
    target[offset + 3] = (byte) value;
  }
}
