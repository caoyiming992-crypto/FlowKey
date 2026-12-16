package dev.flowkey;

/** Local, worker-only base translation. Lifetime ends with this preview. */
final class Draft {
    interface Translator { String translate(String source) throws Exception; }
    final String source;
    private String base;
    Draft(String source){this.source=source;}
    String render(Tone tone,Translator translator)throws Exception{
        String phrase=tone.phrase(source);
        if(phrase!=null)return phrase;
        if(base==null)base=translator.translate(source);
        return tone.local(base);
    }
}
