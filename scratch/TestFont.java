import java.io.File;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

public class TestFont {
    public static void main(String[] args) throws Exception {
        PDDocument doc = new PDDocument();
        PDPage page = new PDPage(PDRectangle.A4);
        doc.addPage(page);
        File fontFile = new File("C:/Windows/Fonts/arial.ttf");
        PDType0Font font = PDType0Font.load(doc, fontFile);
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            cs.beginText();
            cs.setFont(font, 12);
            cs.newLineAtOffset(50, 750);
            cs.showText("Testing Rupee: \u20B9 120,000");
            cs.endText();
        }
        doc.save("scratch/test_rupee.pdf");
        doc.close();
        System.out.println("SUCCESS_FONT");
    }
}
