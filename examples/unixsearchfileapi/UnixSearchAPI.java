import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

interface Node{
    String getName();
    long getSize();
}

class FileNode implements Node{
    private final String name;
    private final long size;

    public FileNode(String name, long size){
        this.name = name;
        this.size = size;
    }

    @Override
    public String getName(){
        return this.name;
    }

    @Override 
    public long getSize(){
        return this.size;
    }

    public String getExtension(){
        return name.split(".")[1];
    }
}


class DirNode implements Node{
    private final String name;
    private final List<Node> childs = new ArrayList<>();

    public DirNode(String name){
        this.name = name;
    }

    @Override
    public String getName(){
        return this.name;
    }

    public DirNode addNode(Node child){
        this.childs.add(child);
        System.out.println("Node added into directory successfully...");
        return this;
    }

    public List<Node> getChilds(){
        return Collections.unmodifiableList(childs);

    }

    @Override
    public long getSize(){
        long size = 0 ;
        for(Node child: childs){
            size += child.getSize();
        }
        return size;
    }

    public String getExtension(){
        return name.split(".")[1];
    }
}


/**
 * Filter
 */
interface Filter {
    boolean valid(FileNode file);
}

class NameFilter implements  Filter{

    private final String nameSearch;

    public NameFilter(String nameSearch){
        this.nameSearch = nameSearch;
    }

    @Override
    public boolean valid(FileNode file) {
        return file.getName().contains(nameSearch);
    }
}

class SizeFilter implements  Filter{

    private final long size;

    public SizeFilter(long size){
        this.size = size;
    }

    @Override
    public boolean valid(FileNode file) {
        return file.getSize() > size;
    }
}

class ExtensionFilter implements  Filter{

    private final String extension;

    public ExtensionFilter(String extension){
        this.extension = extension;
    }

    @Override
    public boolean valid(FileNode file) {

        return file.getName().split("\\.")[1].equals(extension);
    }
}



class ANDFilter implements Filter{
    private final Filter f1, f2;
    public ANDFilter(Filter f1, Filter f2){
        this.f1 = f1;
        this.f2 = f2;
    }
    @Override
    public boolean valid(FileNode file) {
        return f1.valid(file) && f2.valid(file);
    }
}

class ORFilter implements Filter{
    private final Filter f1, f2;
    public ORFilter(Filter f1, Filter f2){
        this.f1 = f1;
        this.f2 = f2;
    }
    @Override
    public boolean valid(FileNode file) {
        return f1.valid(file) || f2.valid(file);
    }
}

class NotFilter implements Filter {

    private final Filter filter;

    public NotFilter(Filter filter) {
        this.filter = filter;
    }

    @Override
    public boolean valid(FileNode file) {
        return !filter.valid(file);
    }
}


class SearchService {
    List<FileNode> result;
    private Filter filter;
    public List<FileNode> search(Node root, Filter filter){
        result = new ArrayList<>();
        this.filter = filter;
        dfs(root);
        return result;
    }

    private void dfs(Node root){
        if(root instanceof FileNode file){
            if(filter.valid(file)){
                result.add(file);
            }
        }
        else if(root instanceof DirNode dir){
            for(Node child: dir.getChilds()){
                dfs(child);
            }
        }
    }
}


public class UnixSearchAPI {
    public static void main(String[] args) {
        DirNode root = new DirNode("root");

        DirNode documents = new DirNode("Documents");
        DirNode projects = new DirNode("Projects");

        root.addNode(projects).addNode(documents);

        root.addNode(new FileNode("rootdata.txt", 100));
        FileNode reportFile = new FileNode("report.pdf", 200);

        documents.addNode(reportFile);
        documents.addNode(new FileNode("resume.pdf", 200));
        documents.addNode(new FileNode("documentdata.txt", 200));

        projects.addNode(new FileNode("Main.java", 500));
        projects.addNode(new FileNode("README.txt", 500));
        projects.addNode(new FileNode("projectsdata.pdf", 500));
        

        
        // filter the file with name is report.pdf
        FileNode file = new FileNode("report.pdf", 8000000);

        Filter nameFilter = new NameFilter("report.pdf");
        Filter extensionFilter = new ExtensionFilter("pdf");
        Filter sizeFilter = new SizeFilter(5000000);

        System.out.println(nameFilter.valid(file));
        System.out.println(extensionFilter.valid(file));
        System.out.println(sizeFilter.valid(file));

        Filter txtFilter = new ExtensionFilter("txt");

        System.out.println(txtFilter.valid(file));


        Filter pdFilter = new ExtensionFilter("pdf");
        Filter textFilter = new ExtensionFilter("txt");
        Filter largeFileFilter = new SizeFilter(100);

        Filter combinedFilter = new ANDFilter(new ORFilter(pdFilter, textFilter), largeFileFilter);

        List<FileNode> files = List.of(
            new FileNode("report.pdf", 8000000),
            new FileNode("resume.pdf", 2000000),
            new FileNode("README.txt", 7000000),
            new FileNode("Main.java", 10000000),
            new FileNode("notes.txt", 500)
        );

        // for(FileNode f: files){
        //     System.out.println("Checking for: " + f.getName() + " : " + combinedFilter.valid(f));
        // }


        SearchService searchService = new SearchService();
        List<FileNode> result = searchService.search(root, combinedFilter);
        System.out.println("Search service result...");
        for(FileNode f: result){
            System.out.print(f.getName() +" ");
        }
        System.out.println();




        // for(Node child: documents.getChilds()){
        //     System.out.println(child.getName());
        // }
    }
}
