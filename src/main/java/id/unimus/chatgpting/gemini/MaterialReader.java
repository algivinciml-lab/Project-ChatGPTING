package id.unimus.chatgpting.gemini;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

// Membaca file materi (.pdf, .docx, .pptx).
public final class MaterialReader {
    public static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    static final int MAX_TEXT_LENGTH = 100_000;
    // Batas isi XML setelah diekstrak, mencegah file zip "bom".
    private static final int MAX_XML_BYTES = 20 * 1024 * 1024;
    private static final Pattern SLIDE = Pattern.compile("ppt/slides/slide(\\d+)\\.xml");

    private MaterialReader() {
    }

    public static boolean isSupported(String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        return name.endsWith(".pdf") || name.endsWith(".docx") || name.endsWith(".pptx");
    }

    // IOException berisi pesan yang aman ditampilkan ke pengguna.
    public static Material read(String fileName, byte[] data) throws IOException {
        if (data.length > MAX_FILE_BYTES) {
            throw new IOException("Ukuran file maksimal 10 MB.");
        }
        String name = fileName.toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) {
            if (data.length < 5 || !new String(data, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
                throw new IOException("File PDF tidak valid.");
            }
            return new Material("", data, false);
        }
        if (!name.endsWith(".docx") && !name.endsWith(".pptx")) {
            throw new IOException("Format materi harus PDF, DOCX, atau PPTX.");
        }

        String text = officeText(data, name.endsWith(".docx")).strip();
        if (text.isEmpty()) {
            throw new IOException("Tidak ada teks yang bisa dibaca. Kalau isinya gambar, simpan sebagai PDF.");
        }
        boolean truncated = text.length() > MAX_TEXT_LENGTH;
        return new Material(truncated ? text.substring(0, MAX_TEXT_LENGTH) : text, null, truncated);
    }

    private static String officeText(byte[] data, boolean word) throws IOException {
        // Urut berdasarkan nomor slide (slide10 setelah slide9).
        Map<Integer, String> parts = new TreeMap<>();
        int remaining = MAX_XML_BYTES;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                int order = 0;
                if (word) {
                    if (!entry.getName().equals("word/document.xml")) {
                        continue;
                    }
                } else {
                    Matcher slide = SLIDE.matcher(entry.getName());
                    if (!slide.matches()) {
                        continue;
                    }
                    order = Integer.parseInt(slide.group(1));
                }
                byte[] xml = zip.readNBytes(remaining + 1);
                if (xml.length > remaining) {
                    throw new IOException("Isi file terlalu besar untuk dibaca.");
                }
                remaining -= xml.length;
                parts.put(order, xmlText(new ByteArrayInputStream(xml)));
            }
        } catch (XMLStreamException | IllegalArgumentException exception) {
            throw new IOException("File rusak atau tidak bisa dibaca.", exception);
        }
        return String.join("\n", parts.values());
    }

    // Word dan PowerPoint sama-sama menaruh teks di elemen <t>, dan paragraf di elemen <p>.
    private static String xmlText(InputStream xml) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        XMLStreamReader reader = factory.createXMLStreamReader(xml);

        StringBuilder text = new StringBuilder();
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT && reader.getLocalName().equals("t")) {
                text.append(reader.getElementText());
            } else if (event == XMLStreamConstants.END_ELEMENT && reader.getLocalName().equals("p")) {
                text.append('\n');
            }
        }
        return text.toString();
    }
}
