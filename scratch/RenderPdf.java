import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

public class RenderPdf {
    public static void main(String[] args) throws Exception {
        File file = new File("scratch/SmartBenefitAI_Workflow_59.pdf");
        try (PDDocument doc = Loader.loadPDF(file)) {
            PDFRenderer renderer = new PDFRenderer(doc);
            int pages = doc.getNumberOfPages();
            System.out.println("Rendering " + pages + " pages...");
            for (int i = 0; i < pages; i++) {
                BufferedImage image = renderer.renderImageWithDPI(i, 150);
                File outFile = new File("scratch/wf59_page_" + (i + 1) + ".png");
                ImageIO.write(image, "PNG", outFile);
                System.out.println("Saved page " + (i + 1) + " to " + outFile.getAbsolutePath());
            }
        }
    }
}
