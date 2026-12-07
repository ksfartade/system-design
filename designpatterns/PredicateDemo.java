import java.util.List;
import java.util.function.Predicate;



class FileItem {
    String name;
    String extension;
    FileItem(String name, String extension) {
        this.name = name;
        this.extension = extension;
    }
    @Override
    public String toString() {
        return name + "." + extension;
    }
}

public class PredicateDemo {
    public static void main(String[] args) {
        List<FileItem> files = List.of(
            new FileItem("invoice_jan", "pdf"),
            new FileItem("invoice_feb", "txt"),
            new FileItem("report_jan", "pdf"),
            new FileItem("notes", "txt"),
            new FileItem("invoice_draft", "pdf")
        );
        Predicate<FileItem> nameHasInvoice = f -> f.name.contains("invoice");
        Predicate<FileItem> isPdf = f -> f.extension.equals("pdf");
        Predicate<FileItem> isTxt = f -> f.extension.equals("txt");
        Predicate<FileItem> invoicePdf = nameHasInvoice.and(isPdf);
        Predicate<FileItem> pdfOrTxt = isPdf.or(isTxt);
        Predicate<FileItem> notPdf = isPdf.negate();

        System.out.println(isPdf.test(files.get(0)));
        files.stream().filter(invoicePdf).forEach(System.out::println);
        files.stream().filter(pdfOrTxt).forEach(System.out::println);
        files.stream().filter(notPdf).forEach(System.out::println);
    }
}
