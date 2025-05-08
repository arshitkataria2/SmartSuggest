package org.smartsuggest;

import org.fusesource.jansi.AnsiConsole;
import org.jline.reader.*;
import org.jline.reader.impl.CompletionMatcherImpl;
import org.jline.terminal.TerminalBuilder;
import java.io.*;
import java.util.*;

public class Main {
    enum SearchMode {
        HARD_SEARCH,
        FUZZY_SEARCH
    }

    public static void main(String[] args) throws Exception {
        Autocomplete ac = new Autocomplete();
        ac.loadCSV("brands.csv", true);
        ac.loadCSV("sentences_database.csv", false);
        ac.loadCSV("another_sentences.csv", false);
        ac.loadCSV("quotes.csv", false);
        ac.loadCSV("greetings.csv", false);

        AnsiConsole.systemInstall();

        LineReader reader = LineReaderBuilder.builder()
                .terminal(TerminalBuilder.builder().system(true).build())
                .completer(new AutoCompleter(ac))
                .completionMatcher(new CompletionMatcherImpl())
                .option(LineReader.Option.CASE_INSENSITIVE, true)
                .option(LineReader.Option.CASE_INSENSITIVE_SEARCH, true)
                .option(LineReader.Option.AUTO_FRESH_LINE, false)
                .option(LineReader.Option.COMPLETE_IN_WORD, true)
                .build();

        while (true) {
            try {
                System.out.println("\n===== SEARCH MODE SELECTION =====");
                System.out.println("1. Hard Search");
                System.out.println("2. Fuzzy Search");
                System.out.println("0. Exit");

                String modeChoice = reader.readLine("Select search mode: ");

                if (modeChoice.equals("0")) {
                    System.out.println("Exiting application...");
                    break;
                }

                SearchMode mode;
                if (modeChoice.equals("1")) {
                    mode = SearchMode.HARD_SEARCH;
                    System.out.println("Hard Search mode selected.");
                } else if (modeChoice.equals("2")) {
                    mode = SearchMode.FUZZY_SEARCH;
                    System.out.println("Fuzzy Search mode selected.");
                } else {
                    System.out.println("Invalid option. Defaulting to Fuzzy Search.");
                    mode = SearchMode.FUZZY_SEARCH;
                }

                String line = reader.readLine("Enter query> ");

                if (!line.isEmpty()) {
                    if (mode == SearchMode.HARD_SEARCH) {
                        System.out.println("Suggestion: ");
                        System.out.println(line);
                    } else {
                        List<String> bs = ac.suggestBrands(line, 20);
                        if (!bs.isEmpty()) {
                            System.out.println("Brand suggestions: " + bs);
                        } else {
                            System.out.println("Word suggestions: " + ac.suggestWords(line, 5));
                            System.out.println("Sentence suggestions: " + ac.suggestSentences(line, 5));
                        }
                    }
                }
            } catch (UserInterruptException | EndOfFileException e) {
                break;
            }
        }
    }
}

class AutoCompleter implements Completer {
    private Autocomplete ac;

    AutoCompleter(Autocomplete ac) {
        this.ac = ac;
    }

    public void complete(LineReader r, ParsedLine p, List<Candidate> c) {
        String buf = p.line().trim();
        if (buf.isEmpty()) return;
        List<String> bs = ac.suggestBrands(buf, 20);
        if (!bs.isEmpty()) {
            for (String s : bs) c.add(new Candidate(s, s.toUpperCase(), null, "BRAND", null, null, true));
            return;
        }
        for (String w : ac.suggestWords(buf, 20)) c.add(new Candidate(w));
        for (String s : ac.suggestSentences(buf, 20)) c.add(new Candidate(s));
    }
}

class TrieNode {
    Map<Character, TrieNode> children = new HashMap<>();
    List<String> words = new ArrayList<>();
}

class Trie {
    private TrieNode root = new TrieNode();

    void insert(String s) {
        TrieNode node = root;
        for (char ch : s.toLowerCase().toCharArray()) {
            node = node.children.computeIfAbsent(ch, k -> new TrieNode());
            if (node.words.size() < 50) node.words.add(s);
        }
    }

    List<String> prefix(String p, int lim) {
        TrieNode node = root;
        for (char ch : p.toLowerCase().toCharArray()) {
            node = node.children.get(ch);
            if (node == null) return Collections.emptyList();
        }
        List<String> out = new ArrayList<>();
        for (String s : node.words) if (out.size() < lim) out.add(s);
        return out;
    }
}

class Autocomplete {
    Trie brands = new Trie(), words = new Trie();
    private List<String> sentences = new ArrayList<>();

    void loadCSV(String f, boolean isBrand) throws IOException {
        InputStream in = getClass().getClassLoader().getResourceAsStream(f);
        if (in == null) {
            File file = new File(f);
            if (file.exists()) in = new FileInputStream(file);
            else return;
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                if (isBrand) brands.insert(line);
                else sentences.add(line);
                for (String w : line.split("\\s+")) words.insert(w);
            }
        }
    }

    List<String> suggestBrands(String q, int lim) { return brands.prefix(q, lim); }
    List<String> suggestWords(String q, int lim) { return words.prefix(q, lim); }

    public List<String> suggestSentences(String q, int lim) {
        String low = q.toLowerCase();
        int n = low.split("\\s+").length;
        Map<String, Integer> f = new HashMap<>();
        Map<String, List<String>> g = new HashMap<>();
        for (String s : sentences) {
            String sl = s.toLowerCase();
            if (!sl.startsWith(low)) continue;
            String[] w = sl.split("\\s+");
            if (w.length > n) {
                f.put(w[n], f.getOrDefault(w[n], 0) + 1);
                g.computeIfAbsent(w[n], k -> new ArrayList<>()).add(s);
            }
        }
        List<String> nxt = new ArrayList<>(f.keySet());
        nxt.sort((a, b) -> f.get(b) - f.get(a));
        Set<String> res = new LinkedHashSet<>();

        if (g.containsKey("")) {
            for (String e : g.get("")) {
                if (res.size() < lim) res.add(e);
            }
        }

        for (String w : nxt) {
            if (res.size() >= lim) break;
            for (String orig : g.get(w)) {
                if (orig.toLowerCase().startsWith(low)) {
                    String[] p = orig.split("\\s+");
                    if (p.length > n) {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < n; i++) sb.append(p[i]).append(i < n - 1 ? " " : "");
                        sb.append(" ").append(p[n]);
                        res.add(sb.toString());
                        break;
                    }
                }
            }
        }

        for (String w : nxt) if (res.size() < lim) for (String full : g.get(w)) if (res.size() < lim) res.add(full);

        return new ArrayList<>(res);
    }
}