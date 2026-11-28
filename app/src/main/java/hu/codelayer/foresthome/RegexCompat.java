package hu.codelayer.foresthome;

/** Regex helpers for Unicode-aware token boundaries on Android runtimes. */
final class RegexCompat {
    private RegexCompat() {}

    /** Replaces Java's ASCII-oriented word boundaries with Unicode letter/number boundaries. */
    static String unicodeWordBoundaries(String regex) {
        StringBuilder result=new StringBuilder(regex.length()+64);
        int cursor=0,boundary=0;
        while(true) {
            int next=regex.indexOf("\\b",cursor);
            if(next<0)break;
            result.append(regex,cursor,next);
            result.append((boundary++&1)==0?"(?<![\\p{L}\\p{N}_])":"(?![\\p{L}\\p{N}_])");
            cursor=next+2;
        }
        result.append(regex,cursor,regex.length());
        return result.toString();
    }
}
