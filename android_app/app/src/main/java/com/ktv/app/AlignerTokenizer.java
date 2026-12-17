package com.ktv.app;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Pure-Java aligner tokenizer: GPT2 byte-level BPE (vocab+merges) + Korean LTokenizer (soynlp port) + space-lang CJK split. */
public class AlignerTokenizer {
    private final Map<String, Integer> vocab = new HashMap<>(200000);
    private final Map<String, Integer> mergeRank = new HashMap<>(200000);
    private final Set<String> koDict = new HashSet<>(30000);

    private static final char[] BYTE_TO_CHAR = new char[256];

    static {
        List<Integer> bs = new ArrayList<>();
        for (int i = '!'; i <= '~'; i++) bs.add(i);
        for (int i = 0xA1; i <= 0xAC; i++) bs.add(i);
        for (int i = 0xAE; i <= 0xFF; i++) bs.add(i);
        List<Integer> cs = new ArrayList<>(bs);
        int n = 0;
        for (int b = 0; b < 256; b++) {
            if (!bs.contains(b)) { bs.add(b); cs.add(256 + n); n++; }
        }
        for (int i = 0; i < bs.size(); i++) BYTE_TO_CHAR[bs.get(i)] = (char) (int) cs.get(i);
    }

    public AlignerTokenizer(File dir) throws IOException {
        for (String ln : Files.readAllLines(new File(dir, "bpe_vocab.txt").toPath(), StandardCharsets.UTF_8)) {
            int t = ln.lastIndexOf('\t');
            if (t > 0) vocab.put(ln.substring(0, t), Integer.parseInt(ln.substring(t + 1)));
        }
        int rank = 0;
        for (String ln : Files.readAllLines(new File(dir, "bpe_merges.txt").toPath(), StandardCharsets.UTF_8)) {
            mergeRank.put(ln, rank++);
        }
        for (String ln : Files.readAllLines(new File(dir, "korean_dict.txt").toPath(), StandardCharsets.UTF_8)) {
            if (!ln.isEmpty()) koDict.add(ln);
        }
    }

    /** GPT2 byte-level BPE on a single word (already pre-split by splitWords). */
    public List<Integer> encodeWord(String word) {
        byte[] bs = word.getBytes(StandardCharsets.UTF_8);
        List<String> parts = new ArrayList<>(bs.length);
        for (byte b : bs) parts.add(String.valueOf(BYTE_TO_CHAR[b & 0xff]));
        while (parts.size() > 1) {
            int bestRank = Integer.MAX_VALUE, bestIdx = -1;
            for (int i = 0; i + 1 < parts.size(); i++) {
                Integer r = mergeRank.get(parts.get(i) + " " + parts.get(i + 1));
                if (r != null && r < bestRank) { bestRank = r; bestIdx = i; }
            }
            if (bestIdx < 0) break;
            parts.set(bestIdx, parts.get(bestIdx) + parts.get(bestIdx + 1));
            parts.remove(bestIdx + 1);
        }
        List<Integer> ids = new ArrayList<>(parts.size());
        for (String p : parts) {
            Integer id = vocab.get(p);
            if (id == null) throw new RuntimeException("BPE token not in vocab: " + p);
            ids.add(id);
        }
        return ids;
    }

    static boolean isCJK(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0x3400 && cp <= 0x4DBF)
                || (cp >= 0x20000 && cp <= 0x2A6DF) || (cp >= 0x2A700 && cp <= 0x2B73F)
                || (cp >= 0x2B740 && cp <= 0x2B81F) || (cp >= 0x2B820 && cp <= 0x2CEAF)
                || (cp >= 0xF900 && cp <= 0xFAFF);
    }

    static String clean(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\'' || Character.isLetterOrDigit(cp)) sb.appendCodePoint(cp);
        }
        return sb.toString();
    }

    /** word_list exactly like qwen_asr Qwen3ForceAlignProcessor.encode_timestamp. */
    public List<String> splitWords(String text, String lang) {
        List<String> out = new ArrayList<>();
        String t0 = text.trim();
        if (t0.isEmpty()) return out;
        String[] segs = t0.split("\\s+");
        if ("korean".equalsIgnoreCase(lang)) {
            for (String seg : segs) {
                String s = seg; // LTokenizer runs on the RAW eojeol; clean each output token after
                if (s.length() <= 2) {
                    String c = clean(s);
                    if (!c.isEmpty()) out.add(c);
                    continue;
                }
                int bestE = 1, bestScore = -1;
                for (int e = 2; e <= s.length(); e++) {
                    int sc = koDict.contains(s.substring(0, e)) ? 1 : 0;
                    // soynlp key = (score, len(left)) desc -> tie favours the LONGEST prefix
                    if (sc > bestScore || (sc == bestScore && e > bestE)) {
                        bestScore = sc; bestE = e;
                    }
                }
                String l = clean(s.substring(0, bestE));
                if (!l.isEmpty()) out.add(l);
                String r = clean(s.substring(bestE));
                if (!r.isEmpty()) out.add(r);
            }
            return out;
        }
        // space-lang (Chinese, English, ...)
        for (String seg : segs) {
            String s = clean(seg);
            if (s.isEmpty()) continue;
            StringBuilder buf = new StringBuilder();
            for (int i = 0; i < s.length(); ) {
                int cp = s.codePointAt(i);
                int cl = Character.charCount(cp);
                if (isCJK(cp)) {
                    if (buf.length() > 0) { out.add(buf.toString()); buf.setLength(0); }
                    out.add(s.substring(i, i + cl));
                } else {
                    buf.appendCodePoint(cp);
                }
                i += cl;
            }
            if (buf.length() > 0) out.add(buf.toString());
        }
        return out;
    }

    /** Full ids: [audio_start] + N x audio_pad + [audio_end] + per word: ids(word) + 2 x timestamp. */
    public long[] buildIds(List<String> words, int nAudio) {
        long[] pre = {151669L, 151670L, 151676L, 151705L};
        List<Long> ids = new ArrayList<>(nAudio + 2 + words.size() * 4);
        ids.add(pre[0]);
        for (int i = 0; i < nAudio; i++) ids.add(pre[2]);
        ids.add(pre[1]);
        for (String w : words) {
            for (int id : encodeWord(w)) ids.add((long) id);
            ids.add(pre[3]); ids.add(pre[3]);
        }
        long[] out = new long[ids.size()];
        for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
        return out;
    }

    // ---------- offline self test (desktop javac) ----------
    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        AlignerTokenizer t = new AlignerTokenizer(dir);
        for (String ln : Files.readAllLines(new File(dir, "tok_cases.txt").toPath(), StandardCharsets.UTF_8)) {
            String[] p = ln.split("\\|", 3);
            String key = p[0], lang = p[1];
            String text = p[2].replace("\\n", "\n");
            int n = Integer.parseInt(Files.readAllLines(new File(dir, "tok_n.txt").toPath(), StandardCharsets.UTF_8).get(0).trim());
            List<String> words = t.splitWords(text, lang);
            long[] got = t.buildIds(words, n);
            String expLine = "";
            for (String l : Files.readAllLines(new File(dir, "tok_expected.txt").toPath(), StandardCharsets.UTF_8)) {
                if (l.startsWith(key + "|")) expLine = l.substring(key.length() + 1);
            }
            String[] es = expLine.trim().split("\\s+");
            int mism = 0;
            if (es.length != got.length) mism = -1;
            else for (int i = 0; i < got.length; i++) if (got[i] != Long.parseLong(es[i])) mism++;
            System.out.println(key + " words=" + words.size() + " len=" + got.length + " expected=" + es.length + " mism=" + mism);
            if (mism != 0) {
                System.out.println("  words=" + words);
                for (int i = 0; i < Math.min(got.length, es.length); i++) {
                    if (got[i] != Long.parseLong(es[i])) { System.out.println("  first diff @" + i + " got " + got[i] + " exp " + es[i]); break; }
                }
            }
        }
    }
}
