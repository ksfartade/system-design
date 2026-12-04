import java.util.*;


/*
When we have multiple dependent operations, we use specification strategy. 
For example to define a filtering, where we need to combine multiple fitlers and pass then to each otehr for their valdiation. 

Strategy pattern is part of the inheritence, where similar entities are tracked by common interface. For example: interface vehicle then class BMW implement vehicle, likewise. 
*/

// ---------- domain ----------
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

interface Filter{
    boolean isSatisfiedBy(FileItem file);
}


class NameBasedFilter implements  Filter{

    String searchName ;
    public NameBasedFilter(String searchName){
        this.searchName = searchName;
    }
    @Override
    public boolean isSatisfiedBy(FileItem file) {
        return file.name.contains(searchName);
    }
}

class ExtensionBasedFilter implements  Filter{

    String extension ;
    public ExtensionBasedFilter(String extension){
        this.extension = extension;
    }
    @Override
    public boolean isSatisfiedBy(FileItem file) {
        return file.extension.equals(extension);
    }
}

class ORFilter implements  Filter{

    Filter f1, f2;
    public ORFilter(Filter f1, Filter f2){
        this.f1 = f1;
        this.f2 = f2;
    }

    @Override
    public boolean isSatisfiedBy(FileItem file) {
        return f1.isSatisfiedBy(file) || f2.isSatisfiedBy(file);
    }
}

class ANDFilter implements  Filter{

    Filter f1, f2;
    public ANDFilter(Filter f1, Filter f2){
        this.f1 = f1;
        this.f2 = f2;
    }

    @Override
    public boolean isSatisfiedBy(FileItem file) {
        return f1.isSatisfiedBy(file) && f2.isSatisfiedBy(file);
    }
}

public class SpecificationPattern {
    public static void main(String[] args) {
        List<FileItem> files = List.of(
            new FileItem("invoice_jan", "pdf"),
            new FileItem("invoice_feb", "txt"),
            new FileItem("report_jan", "pdf"),
            new FileItem("notes", "txt"),
            new FileItem("invoice_draft", "pdf")
        );
        // AND: name contains "invoice" AND extension is "pdf"
        Filter filter = new ANDFilter(new NameBasedFilter("invoice"), new ExtensionBasedFilter("pdf"));

        for(FileItem file: files){
            boolean valid = filter.isSatisfiedBy(file);
    
            System.out.println("Result on one file node:: " + file + " is:: " + valid);
        }
    }
}
