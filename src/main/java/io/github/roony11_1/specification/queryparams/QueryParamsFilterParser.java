package io.github.roony11_1.specification.queryparams;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

import io.github.roony11_1.specification.core.filter.FilterConditions;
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

    private static String toCoreSyntax(String value)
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
