package net.runelite.host;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** LinkScan on the PC (stubcheck.sh): args[0] api-missing.txt, then converted jars. Per jar what the app lacks of what it asks for; of several, each of those with who asks. */
public final class LinkCheck {
    public static void main(String[] args) throws Exception {
        List<String> undone = Files.readAllLines(new File(args[0]).toPath());
        Map<String, List<String>> by = new TreeMap<>();
        for (int i = 1; i < args.length; i++) {
            String name = new File(args[i]).getName().replaceFirst("\\.jar$", "");
            List<String> missing = LinkScan.missing(new File(args[i]), LinkCheck.class.getClassLoader(), undone);
            System.out.println("== " + name + ": " + (missing.isEmpty() ? "nothing" : missing.size()));
            for (String m : missing) {
                System.out.println(m);
                by.computeIfAbsent(m, k -> new ArrayList<>()).add(name);
            }
        }
        if (args.length < 3) return;
        System.out.println("== all");
        by.entrySet().stream().sorted((a, b) -> b.getValue().size() - a.getValue().size())
            .forEach(e -> System.out.println(e.getValue().size() + "\t" + e.getKey() + "\t" + String.join(" ", e.getValue())));
    }
}
