import java.util.Arrays;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import com.sun.source.util.JavacTask;

/** Parse-only check avoids claiming Android compilation without Android SDK/dependencies. */
public final class JavaSourceSyntaxCheck {
    public static void main(String[] args) throws Exception {
        JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics=new DiagnosticCollector<>();
        try (StandardJavaFileManager manager=compiler.getStandardFileManager(diagnostics,null,null)) {
            Iterable<? extends JavaFileObject> sources=manager.getJavaFileObjectsFromStrings(Arrays.asList(args));
            JavacTask task=(JavacTask)compiler.getTask(null,manager,diagnostics,
                    Arrays.asList("-proc:none"),null,sources);
            task.parse();
            int errors=0;
            for (Diagnostic<? extends JavaFileObject> d:diagnostics.getDiagnostics()) {
                if (d.getKind()==Diagnostic.Kind.ERROR) {
                    System.err.println(d);errors++;
                }
            }
            if(errors>0)System.exit(1);
            System.out.println("PARSE_OK "+args.length+" Java files");
        }
    }
}
