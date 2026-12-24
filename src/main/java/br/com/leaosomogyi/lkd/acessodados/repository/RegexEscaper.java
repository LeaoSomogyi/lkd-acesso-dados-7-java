package br.com.leaosomogyi.lkd.acessodados.repository;

/**
 * Escapa o texto do usuário antes de virar regex: sem isso, {@code q=.*} casaria com tudo.
 * <p>
 * Por que não {@code Pattern.quote}? Ele gera {@code \Q...\E}, e o {@code Regex.Escape} do .NET escapa espaço e {@code #}. Os
 * dois funcionam no Mongo, mas a consulta gravada no log e no profiler ficaria diferente em cada stack. O repo .NET tem esta
 * mesma função e a mesma tabela de testes.
 */
public final class RegexEscaper {

    private static final String SPECIAL = "\\^$.|?*+()[]{}-";

    private RegexEscaper() {
    }

    public static String escape(String text) {
        StringBuilder escaped = new StringBuilder(text.length() + 8);
        for (char c : text.toCharArray()) {
            if (SPECIAL.indexOf(c) >= 0) {
                escaped.append('\\');
            }
            escaped.append(c);
        }
        return escaped.toString();
    }
}
