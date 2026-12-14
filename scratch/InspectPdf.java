import java.io.File;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

public class InspectPdf {
    public static void main(String[] args) throws Exception {
        File file = new File("scratch/SmartBenefitAI_Workflow_59.pdf");
        try (PDDocument doc = Loader.loadPDF(file)) {
            int pages = doc.getNumberOfPages();
            System.out.println("TOTAL_PAGES: " + pages);
            PDFTextStripper stripper = new PDFTextStripper();
            for (int i = 1; i <= pages; i++) {
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                System.out.println("\n---------------- PAGE " + i + " ----------------");
                String text = stripper.getText(doc);
                System.out.println(text.trim());
            }
        }
    }
}
