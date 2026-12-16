package dev.flowkey;

import java.io.*;
import java.nio.file.*;
import java.util.List;

/** Materialize the 26 most expensive prefix scans once at build time. */
public final class Initials {
    public static void main(String[] args) throws IOException {
        Path source=Paths.get(args[0]);
        WordIndex words=new WordIndex(Files.newInputStream(source));
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Paths.get(args[1]))))){
            for(char letter='a';letter<='z';letter++){
                List<String> results=words.completions(String.valueOf(letter));
                out.writeByte(results.size());
                for(String value:results)out.writeUTF(value);
            }
            Files.copy(source,out);
        }
    }
}
