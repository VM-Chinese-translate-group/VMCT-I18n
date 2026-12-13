package com.bawnorton.super_early;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import net.minecraftforge.fml.earlydisplay.*;

final class VmctLabels {
    private static final Properties texts = new Properties();
    private static final Map<Character, byte[]> glyphs = new HashMap<>();

    static {
        if ("zh_cn".equals(EarlyLanguage.requestedLanguage(Path.of(".")))) {
            try (var data = new DataInputStream(resource("vmct.bin"));
                 var lang = new InputStreamReader(resource("zh_cn.properties"), StandardCharsets.UTF_8)) {
                for (int i = data.readUnsignedShort(); i > 0; i--) {
                    char ch = data.readChar();
                    byte[] runs = new byte[data.readUnsignedShort()];
                    data.readFully(runs);
                    glyphs.put(ch, runs);
                }
                texts.load(lang);
            } catch (IOException | IllegalArgumentException e) {
                texts.clear();
                System.err.println("VMCT Super Early: " + e);
            }
        }
    }

    private static InputStream resource(String name) throws IOException {
        var stream = VmctLabels.class.getResourceAsStream(name);
        if (stream == null) throw new FileNotFoundException(name);
        return stream;
    }

    static String translate(String value) {
        if (texts.isEmpty() || value == null) return null;
        if (value.endsWith("s elapsed")) return number(value, "s elapsed", "elapsed");
        if (value.endsWith(" logical cores")) return number(value, " logical cores", "cores");
        if (value.startsWith("Working through ") || value.endsWith(" working")) {
            String phase = value.startsWith("Working through ") ? value.substring(16)
                    : value.substring(0, value.length()-8);
            for (String key : texts.stringPropertyNames())
                if (key.equalsIgnoreCase(phase)) return texts.getProperty(key);
            return null;
        }
        return texts.getProperty(value);
    }

    private static String number(String s, String suffix, String key) {
        String digits = s.substring(0, s.length()-suffix.length());
        if (digits.isEmpty() || !digits.chars().allMatch(c -> c >= '0' && c <= '9')) return null;
        return texts.getProperty(key).replace("%s", digits);
    }

    private static int advance(char c) {
        return c == ' ' ? 5 : c < 128 ? 11 : 19;
    }

    static int width(SimpleFont font, String value) {
        String text = translate(value);
        if (text == null) return font.stringWidth(value);
        int width = 0;
        for (int i=0; i<text.length(); i++) width += advance(text.charAt(i));
        return width;
    }

    // One BAR batch per translated label. Each triple encodes a horizontal ink run.
    static boolean draw(SimpleBufferBuilder buffer, RenderElement.DisplayContext context,
                        int x, int y, String value, int color, int right) {
        String text = translate(value);
        if (text == null) return false;
        if (text.isEmpty() || x + advance(text.charAt(0)) > right) return true;
        context.elementShader().updateTextureUniform(0);
        context.elementShader().updateRenderTypeUniform(ElementShader.RenderType.BAR);
        buffer.begin(SimpleBufferBuilder.Format.POS_TEX_COLOR, SimpleBufferBuilder.Mode.QUADS);
        for (int i=0; i<text.length(); i++) {
            char c = text.charAt(i);
            if (x + advance(c) > right) break;
            byte[] runs = glyphs.get(c);
            if (runs != null) for (int j=0; j<runs.length; j+=3) {
                int top = y + 7 + runs[j];
                QuadHelper.loadQuad(buffer, x+runs[j+1], x+runs[j+2], top, top+1, 0,0,0,0,color);
            }
            x += advance(c);
        }
        buffer.draw();
        return true;
    }
}
