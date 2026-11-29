package io.github.roony11_1.specification.queryparams;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import io.github.roony11_1.specification.core.exceptions.FilterErrorCode;
import io.github.roony11_1.specification.core.exceptions.FilterException;
import io.github.roony11_1.specification.core.filter.FilterCondition;
import io.github.roony11_1.specification.core.filter.FilterExpression;
import io.github.roony11_1.specification.core.filter.FilterableFields;
import io.github.roony11_1.specification.core.filter.FilterableFilterParser;
import io.github.roony11_1.specification.core.parser.DefaultFilterParser;
import io.github.roony11_1.specification.core.parser.IFilterParser;

/**
 * Adaptador de una <b>cadena de filtro logico</b> a
 * {@link FilterExpression} (<b>AND</b> / <b>OR</b> / <b>NOT</b>, agrupacion).
 * <p>
 * Complementa {@link QueryParamsFilterParser} (que produce {@code
 * FilterConditions} = <b>AND</b> plano) sin cambiarlo. Reutiliza la sintaxis
 * por campo del core ({@code field=value}, {@code field=op|value...},
 * {@code field=op:value...}, {@code in:a,b}, {@code between:a,b}, escape
 * {@code \|} / {@code \\}, sintaxis nativa {@code |}) y las mismas reglas de
 * <b>alias</b> y <b>allowlist</b> ({@link FilterableFilterParser} /
 * {@link FilterableFields}, <b>default-deny</b>, sin enumerar la allowlist).
 * <p>
 * <b>Gramatica</b> (keywords <b>case-insensitive</b>; espacios
 * insignificantes fuera de {@code [...]}):
 * <pre>
 *   expression := or
 *   or         := and (OR and)*
 *   and        := not (AND not)*
 *   not        := NOT not | primary
 *   primary    := '(' expression ')' | '[' field '=' value ']'
 * </pre>
 * Cada condicion va entre corchetes {@code [field=value]} para que su
 * <b>valor no colisione</b> con {@code AND}/{@code OR}/{@code NOT}, parentesis
 * ni separadores. Dentro de {@code [...]}, el {@code =} <b>primero</b> separa
 * campo y valor; el valor usa la sintaxis del core. Un {@code ]} literal en
 * el valor se escribe {@code \]}. Se requiere keyword explicito {@code AND}
 * o {@code OR} entre condiciones; la lista plana sin keywords es
 * {@link QueryParamsFilterParser#parse(Map)}.
 * <p>
 * <b>NULL/2VL</b>, semantica de evaluacion, vacios, etc.: ver
 * {@link FilterExpression}. <b>Sin XOR.</b> <b>Aditivo; sin breaking.</b>
 * <p>
 * <b>{@code page}/{@code size}/{@code sort}:</b> reservados; una condicion
 * sobre ellos se <b>rechaza</b> ({@code INVALID_FIELD}), no se omite, porque
 * omitir una hoja dentro de {@code OR}/{@code NOT} cambiaria la proposicion.
 * <p>
 * <b>Aliases:</b> query-params {@code aliases} (key -> key') se aplican antes;
 * {@link FilterableFilterParser} resuelve luego alias del modelo; un alias no
 * abre un campo no declarado. <b>Allowlist:</b> la combinacion logica no
 * amplia; cada hoja se valida.
 */
public final class QueryParamsExpressionParser
{
    private static final IFilterParser DEFAULT_PARSER = DefaultFilterParser.withDefaults();

    private QueryParamsExpressionParser()
    {
    }

    public static FilterExpression parse(String filter)
    {
        return parse(filter, Map.of(), DEFAULT_PARSER);
    }

    public static FilterExpression parse(String filter, Map<String, String> aliases)
    {
        return parse(filter, aliases, DEFAULT_PARSER);
    }

    public static FilterExpression parse(String filter, Map<String, String> aliases, IFilterParser parser)
    {
        Objects.requireNonNull(parser, "parser must not be null");

        if (filter == null || filter.isBlank())
            return FilterExpression.and();

        Map<String, String> aliasMap = aliases != null ? aliases : Map.of();

        return new ExpressionParser(filter, aliasMap, parser).parse();
    }

    /**
     * Igual que {@link #parse(String, Map)}, con <b>allowlist</b> nativa
     * ({@link FilterableFields#of(Class)} + {@link FilterableFilterParser};
     * <b>default-deny</b>; rechazo en core; no se enumera la allowlist).
     *
     * @throws NullPointerException si {@code entityType} es {@code null}
     */
    public static FilterExpression parse(String filter, Class<?> entityType)
    {
        Objects.requireNonNull(entityType, "entityType must not be null");

        return parse(filter, entityType, null, DEFAULT_PARSER);
    }

    /**
     * Igual que {@link #parse(String, Class)}, con {@code aliases}
     * query-params (se aplican antes; encadenados con los alias del modelo;
     * un alias no abre un campo no declarado). {@code aliases == null} -> vacio.
     *
     * @throws NullPointerException si {@code entityType} es {@code null}
     */
    public static FilterExpression parse(String filter, Class<?> entityType, Map<String, String> aliases)
    {
        Objects.requireNonNull(entityType, "entityType must not be null");

        return parse(filter, entityType, aliases, DEFAULT_PARSER);
    }

    /**
     * Igual que {@link #parse(String, Class, Map)}, con {@code baseParser}
     * custom para sintaxis/valores (la allowlist se aplica <b>encima</b>).
     *
     * @throws NullPointerException si {@code entityType} o {@code baseParser} es {@code null}
     */
    public static FilterExpression parse(
        String filter, Class<?> entityType, Map<String, String> aliases, IFilterParser baseParser)
    {
        Objects.requireNonNull(entityType, "entityType must not be null");
        Objects.requireNonNull(baseParser, "parser must not be null");

        FilterableFields fields = FilterableFields.of(entityType);
        FilterableFilterParser restricted = new FilterableFilterParser(fields, baseParser);

        return parse(filter, aliases, restricted);
    }

    // ---------------- recursive descent ----------------

    private static final class ExpressionParser
    {
        private final String input;
        private final int length;
        private final Map<String, String> aliasMap;
        private final IFilterParser parser;
        private int pos;

        private ExpressionParser(String input, Map<String, String> aliasMap, IFilterParser parser)
        {
            this.input = input;
            this.length = input.length();
            this.aliasMap = aliasMap;
            this.parser = parser;
        }

        private FilterExpression parse()
        {
            FilterExpression expression = parseOr();

            skipWhitespace();

            if (pos != length)
                throw error("Tokens inesperados al final: '" + input.substring(pos) + "'");

            return expression;
        }

        private FilterExpression parseOr()
        {
            FilterExpression left = parseAnd();

            while (eatKeyword("OR"))
                left = FilterExpression.or(left, parseAnd());

            return left;
        }

        private FilterExpression parseAnd()
        {
            FilterExpression left = parseNot();

            while (eatKeyword("AND"))
                left = FilterExpression.and(left, parseNot());

            return left;
        }

        private FilterExpression parseNot()
        {
            skipWhitespace();

            if (eatKeyword("NOT"))
                return FilterExpression.not(parseNot());

            return parsePrimary();
        }

        private FilterExpression parsePrimary()
        {
            skipWhitespace();

            if (pos >= length)
                throw error("Se esperaba '(', '[' o NOT");

            char current = input.charAt(pos);

            if (current == '(')
            {
                pos++;

                FilterExpression inner = parseOr();

                skipWhitespace();

                if (pos >= length || input.charAt(pos) != ')')
                    throw error("Falta ')'");

                pos++;

                return inner;
            }

            if (current == '[')
                return parseCondition();

            throw error("Se esperaba '(', '[' o NOT, encontrado '" + current + "'");
        }

        private FilterExpression parseCondition()
        {
            // estamos en '['
            pos++;

            StringBuilder content = new StringBuilder();

            while (pos < length)
            {
                char c = input.charAt(pos);

                if (c == '\\' && pos + 1 < length)
                {
                    char next = input.charAt(pos + 1);

                    if (next == ']')
                    {
                        content.append(']');
                        pos += 2;
                        continue;
                    }

                    // preservar escapes del core (\|, \\) para el parser por campo
                    content.append('\\').append(next);
                    pos += 2;
                    continue;
                }

                if (c == ']')
                {
                    pos++;

                    return buildCondition(content.toString());
                }

                content.append(c);
                pos++;
            }

            throw error("Falta ']' en la condicion");
        }

        private FilterExpression buildCondition(String content)
        {
            int eq = content.indexOf('=');

            if (eq < 0)
                throw error("Condicion sin '=': '" + content + "' (formato [field=value])");

            String field = content.substring(0, eq).trim();

            if (field.isEmpty())
                throw error("Campo vacio en la condicion");

            if (FilterableFields.RESERVED_FIELDS.contains(field))
                throw new FilterException(
                    FilterErrorCode.INVALID_FIELD, field,
                    "Campo reservado no filtrable");

            // exclusion original (sin alias); un alias no reabre reservados
            String aliased = aliasMap.getOrDefault(field, field);

            if (FilterableFields.RESERVED_FIELDS.contains(aliased))
                throw new FilterException(
                    FilterErrorCode.INVALID_FIELD, field,
                    "Campo reservado no filtrable");

            String rawValue = content.substring(eq + 1).trim();
            String coreValue = QueryParamsFilterParser.toCoreSyntax(rawValue);

            if (coreValue == null || coreValue.isEmpty())
                throw error("Valor vacio en la condicion '" + field + "'");

            String internalField = aliasMap.getOrDefault(field, field);

            Optional<FilterCondition> parsed = parser.parse(internalField, coreValue);

            if (parsed.isEmpty())
                throw error("Condicion sin filtro para el campo '" + field + "'");

            return FilterExpression.condition(parsed.get());
        }

        private boolean eatKeyword(String keyword)
        {
            skipWhitespace();

            int end = pos + keyword.length();

            if (end > length || !input.regionMatches(true, pos, keyword, 0, keyword.length()))
                return false;

            // boundary: el keyword no es prefijo de un identificador
            if (end < length && isIdentifierChar(input.charAt(end)))
                return false;

            pos = end;

            return true;
        }

        private static boolean isIdentifierChar(char c)
        {
            return Character.isLetterOrDigit(c) || c == '_';
        }

        private void skipWhitespace()
        {
            while (pos < length && Character.isWhitespace(input.charAt(pos)))
                pos++;
        }

        private FilterException error(String message)
        {
            return new FilterException(
                FilterErrorCode.INVALID_OPERATOR, null,
                message + " [en posicion " + pos + "]");
        }
    }
}
