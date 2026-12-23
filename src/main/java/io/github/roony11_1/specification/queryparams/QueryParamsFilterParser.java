package io.github.roony11_1.specification.queryparams;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

import io.github.roony11_1.specification.core.filter.FilterConditions;
import io.github.roony11_1.specification.core.filter.FilterableFields;
import io.github.roony11_1.specification.core.filter.FilterableFilterParser;
import io.github.roony11_1.specification.core.parser.DefaultFilterParser;
import io.github.roony11_1.specification.core.parser.IFilterParser;

/**
 * Adaptador de parametros de consulta HTTP a {@link FilterConditions}.
 * <p>
 * Traduce la sintaxis con dos puntos ({@code gte:100}) a la sintaxis nativa del
 * core ({@code gte|100}) y delega el parsing en un {@link IFilterParser}.
 */
public final class QueryParamsFilterParser
{
    private static final Set<String> EXCLUDED_PARAMS = Set.of("page", "size", "sort");
    private static final String IN_PREFIX = "in:";
    private static final String BETWEEN_PREFIX = "between:";

    private static final IFilterParser DEFAULT_PARSER = DefaultFilterParser.withDefaults();

    private QueryParamsFilterParser()
    {
    }

    public static FilterConditions parse(Map<String, String> params)
    {
        return parse(params, Map.of(), DEFAULT_PARSER);
    }

    public static FilterConditions parse(Map<String, String> params, Map<String, String> aliases)
    {
        return parse(params, aliases, DEFAULT_PARSER);
    }

    public static FilterConditions parse(
        Map<String, String> params, Map<String, String> aliases, IFilterParser parser)
    {
        Objects.requireNonNull(parser, "parser must not be null");

        FilterConditions conditions = new FilterConditions();

        if (params == null || params.isEmpty())
            return conditions;

        Map<String, String> aliasMap = aliases != null ? aliases : Map.of();

        for (Map.Entry<String, String> entry : params.entrySet())
        {
            String key = entry.getKey();

            if (EXCLUDED_PARAMS.contains(key))
                continue;

            String field = aliasMap.getOrDefault(key, key);
            String rawValue = toCoreSyntax(entry.getValue());

            parser.parse(field, rawValue).ifPresent(conditions::add);
        }

        return conditions;
    }

    /**
     * Igual que {@link #parse(Map)}, pero con <b>allowlist</b>: solo se aceptan
     * campos declarados filtrables en {@code entityType} (via {@code @Filterable}
     * y/o {@link io.github.roony11_1.specification.core.filter.FilterableModel};
     * <b>estrategia hibrida</b>; politica {@code @FilterMode} del modelo o
     * {@code STRICT} por defecto = <b>default-deny</b>). Construye un
     * {@link FilterableFilterParser} por entidad ({@link FilterableFields#of(Class)})
     * con base {@link DefaultFilterParser#withDefaults()}; el rechazo ocurre en
     * core ({@code FilterException} {@code INVALID_FIELD}/{@code INVALID_OPERATOR});
     * no se enumera al cliente la allowlist. En {@code FilterPolicy.OPEN} pasan
     * todos los campos legibles salvo {@code @NotFilterable}, que gana siempre.
     * {@code page}/{@code size}/{@code sort}
     * siguen excluidos; vacios -> sin condicion. Firmas sin {@code entityType}
     * intactas (permiten todo).
     *
     * @throws NullPointerException si {@code entityType} es {@code null}
     */
    public static FilterConditions parse(Map<String, String> params, Class<?> entityType)
    {
        Objects.requireNonNull(entityType, "entityType must not be null");

        return parse(params, entityType, null, DEFAULT_PARSER);
    }

    /**
     * Igual que {@link #parse(Map, Class)}, con {@code aliases} de query-params
     * (external key -> internal; se aplican <b>antes</b> de la allowlist; se
     * encadenan con los alias de {@code FilterableFields}; un alias no abre un
     * campo no declarado; {@code page}/{@code size}/{@code sort} se excluyen
     * sobre la clave original y no se reabren). {@code aliases == null} -> vacio.
     *
     * @throws NullPointerException si {@code entityType} es {@code null}
     */
    public static FilterConditions parse(
        Map<String, String> params, Class<?> entityType, Map<String, String> aliases)
    {
        Objects.requireNonNull(entityType, "entityType must not be null");

        return parse(params, entityType, aliases, DEFAULT_PARSER);
    }

    /**
     * Igual que {@link #parse(Map, Class, Map)}, con {@code baseParser} custom
     * para sintaxis/valores (la allowlist se aplica <b>encima</b> en
     * {@link FilterableFilterParser}); {@code params}/{@code aliases} nulos ->
     * sin condiciones / alias vacio.
     *
     * @throws NullPointerException si {@code entityType} o {@code baseParser} es {@code null}
     */
    public static FilterConditions parse(
        Map<String, String> params, Class<?> entityType,
        Map<String, String> aliases, IFilterParser baseParser)
    {
        Objects.requireNonNull(entityType, "entityType must not be null");
        Objects.requireNonNull(baseParser, "parser must not be null");

        FilterableFields fields = FilterableFields.of(entityType);
        FilterableFilterParser parser = new FilterableFilterParser(fields, baseParser);

        return parse(params, aliases, parser);
    }

    static String toCoreSyntax(String value)
    {
        if (value == null || hasNativePrefix(value))
            return value;

        int colonIndex = value.indexOf(':');

        if (colonIndex <= 0)
            return value;

        String operator = value.substring(0, colonIndex);

        if (!operator.matches("[A-Za-z_]+"))
            return value;

        return operator + "|" + value.substring(colonIndex + 1);
    }

    private static boolean hasNativePrefix(String value)
    {
        return value.regionMatches(true, 0, IN_PREFIX, 0, IN_PREFIX.length())
            || value.regionMatches(true, 0, BETWEEN_PREFIX, 0, BETWEEN_PREFIX.length());
    }
}
