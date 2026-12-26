package id.unimus.chatgpting.gemini;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MaterialReaderTest {
    // Membuat file Office tiruan: pasangan nama entry dan isi XML.
    private static byte[] zip(String... entries) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (int i = 0; i < entries.length; i += 2) {
                zip.putNextEntry(new ZipEntry(entries[i]));
                zip.write(entries[i + 1].getBytes(StandardCharsets.UTF_8));
            }
        }
        return output.toByteArray();
    }

    private static String xml(String text) {
        return "<d xmlns:a=\"urn:x\"><a:p><a:r><a:t>" + text + "</a:t></a:r></a:p></d>";
    }

    @Test
    void readsWordText() throws IOException {
        Material material = MaterialReader.read("Bab1.DOCX", zip("word/document.xml", xml("Isi materi")));

        assertEquals("Isi materi", material.text());
    }

    @Test
    void readsSlidesInNumberOrder() throws IOException {
        byte[] file = zip("ppt/slides/slide10.xml", xml("sepuluh"), "ppt/slides/slide2.xml", xml("dua"));

        assertEquals("dua\n\nsepuluh", MaterialReader.read("a.pptx", file).text());
    }

    @Test
    void rejectsUnsupportedOrEmptyFiles() throws IOException {
        assertThrows(IOException.class, () -> MaterialReader.read("a.doc", new byte[10]));
        assertThrows(IOException.class, () -> MaterialReader.read("a.pdf", "bukan pdf".getBytes()));
        byte[] empty = zip("word/document.xml", xml(""));
        assertThrows(IOException.class, () -> MaterialReader.read("a.docx", empty));
    }
}
