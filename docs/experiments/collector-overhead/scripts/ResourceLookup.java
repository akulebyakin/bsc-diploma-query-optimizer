/**
 * How long a Spring Boot jar looks for a file that none of its libraries has, as PetClinic does for its style sheets on
 * every page. Compile it, then run it with the class path of an application jar:
 * java -cp petclinic-none.jar -Dloader.main=ResourceLookup -Dloader.path=. org.springframework.boot.loader.launch.PropertiesLauncher
 */
public class ResourceLookup {

    public static void main(String[] args) {
        ClassLoader libraries = Thread.currentThread().getContextClassLoader();
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 12; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < 8_000; i++) {
                if (libraries.getResource("META-INF/resources/resources/css/petclinic" + i % 7 + ".css") != null) {
                    throw new IllegalStateException("found");
                }
            }
            if (round >= 6) { // the first rounds warm up
                best = Math.min(best, (System.nanoTime() - start) / 8_000_000.0);
            }
        }
        System.out.printf("%.2f microseconds per lookup%n", best);
    }
}
