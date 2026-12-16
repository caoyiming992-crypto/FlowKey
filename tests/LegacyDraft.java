package dev.flowkey;

/** Test adapter for the unloaded Android service in the 0.2 host benchmark. */
final class Draft {
    interface Translator { String translate(String source)throws Exception; }
    private final String source;
    Draft(String src){source=src;}
    String render(Tone tone,Translator translator)throws Exception{
        String phrase=tone.phrase(source);
        return phrase!=null?phrase:tone.local(translator.translate(source));
    }
}
