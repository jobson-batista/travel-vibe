package br.com.travelvibe.photo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ImageTypeTest {

    private static byte[] bytes(int... values) {
        byte[] b = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            b[i] = (byte) values[i];
        }
        return b;
    }

    static java.util.stream.Stream<Arguments> files() {
        int[] png = {0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        int[] webp = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
        java.util.List<Arguments> list = new java.util.ArrayList<>(java.util.List.of(
                Arguments.of("jpeg", bytes(0xFF, 0xD8, 0xFF, 0xE0), "image/jpeg"),
                Arguments.of("png", bytes(png), "image/png"),
                Arguments.of("webp", bytes(webp), "image/webp"),
                Arguments.of("empty", bytes(), null),
                Arguments.of("too short for jpeg", bytes(0xFF, 0xD8), null),
                Arguments.of("gif", bytes('G', 'I', 'F', '8', '9', 'a', 0, 0, 0, 0, 0, 0), null),
                Arguments.of("html pretending", "<html><body>x</body>".getBytes(), null),
                Arguments.of("RIFF but not WEBP (wav)", bytes('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'A', 'V', 'E'), null)));
        // Every single wrong byte in a signature must be refused (checks each comparison).
        for (int i = 0; i < 3; i++) {
            int[] jpeg = {0xFF, 0xD8, 0xFF};
            jpeg[i] ^= 0x01;
            list.add(Arguments.of("jpeg byte " + i, bytes(jpeg), null));
        }
        for (int i = 0; i < png.length; i++) {
            int[] wrong = png.clone();
            wrong[i] ^= 0x01;
            list.add(Arguments.of("png byte " + i, bytes(wrong), null));
        }
        for (int i : new int[] {0, 1, 2, 3, 8, 9, 10, 11}) {
            int[] wrong = webp.clone();
            wrong[i] ^= 0x01;
            list.add(Arguments.of("webp byte " + i, bytes(wrong), null));
        }
        list.add(Arguments.of("png too short", bytes(0x89, 'P', 'N', 'G'), null));
        list.add(Arguments.of("webp too short", bytes('R', 'I', 'F', 'F', 0, 0, 0, 0), null));
        return list.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("files")
    void detectsTheRealTypeFromTheFirstBytes(String name, byte[] data, String expected) {
        assertThat(ImageType.detect(data)).isEqualTo(Optional.ofNullable(expected));
    }
}
