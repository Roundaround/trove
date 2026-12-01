package me.roundaround.trove.gametest.screenshot;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.Inflater;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PngEncoderTest {
  @Test
  void encodesSignatureHeaderAndPixels() throws Exception {
    int[] argb = {0xFF112233, 0x80445566, 0xFF778899, 0x00AABBCC};
    byte[] png = PngEncoder.encodeRgb(argb, 2, 2);

    assertArrayEquals(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'}, Arrays.copyOf(png, 8));
    ByteBuffer buffer = ByteBuffer.wrap(png, 8, png.length - 8);

    byte[] header = readChunk(buffer, "IHDR");
    ByteBuffer ihdr = ByteBuffer.wrap(header);
    assertEquals(2, ihdr.getInt());
    assertEquals(2, ihdr.getInt());
    assertEquals(8, ihdr.get());
    assertEquals(2, ihdr.get());

    byte[] data = readChunk(buffer, "IDAT");
    Inflater inflater = new Inflater();
    inflater.setInput(data);
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    byte[] chunk = new byte[256];
    while (!inflater.finished()) {
      raw.write(chunk, 0, inflater.inflate(chunk));
    }
    inflater.end();
    assertArrayEquals(new byte[] {
        0, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66,
        0, 0x77, (byte) 0x88, (byte) 0x99, (byte) 0xAA, (byte) 0xBB, (byte) 0xCC}, raw.toByteArray());

    assertEquals(0, readChunk(buffer, "IEND").length);
    assertEquals(0, buffer.remaining());
  }

  @Test
  void rejectsTooFewPixels() {
    assertThrows(IllegalArgumentException.class, () -> PngEncoder.encodeRgb(new int[3], 2, 2));
  }

  private static byte[] readChunk(ByteBuffer buffer, String expectedType) {
    int length = buffer.getInt();
    byte[] type = new byte[4];
    buffer.get(type);
    assertEquals(expectedType, new String(type, StandardCharsets.US_ASCII));
    byte[] data = new byte[length];
    buffer.get(data);
    CRC32 crc = new CRC32();
    crc.update(type);
    crc.update(data);
    assertEquals((int) crc.getValue(), buffer.getInt());
    return data;
  }
}
