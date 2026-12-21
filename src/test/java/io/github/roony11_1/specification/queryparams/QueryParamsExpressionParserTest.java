package io.github.roony11_1.specification.queryparams;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.roony11_1.specification.core.exceptions.FilterErrorCode;
import io.github.roony11_1.specification.core.exceptions.FilterException;
import io.github.roony11_1.specification.core.filter.FilterCondition;
import io.github.roony11_1.specification.core.filter.FilterExpression;
import io.github.roony11_1.specification.core.filter.FilterOperator;
import io.github.roony11_1.specification.core.filter.Filterable;
import io.github.roony11_1.specification.core.memory.InMemoryFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QueryParamsExpressionParserTest
{
    public record Producto(@Filterable String nombre, @Filterable Integer precio, @Filterable String estado) {}

    private static final List<Producto> PRODUCTOS = List.of(
        new Producto("Teclado", 120, "ACTIVO"),
        new Producto("Mouse", 80, "INACTIVO"),
        new Producto("Monitor", 300, "ACTIVO"),
        new Producto("Teclado Pro", 220, "ACTIVO"));

    // ---------------- condicion por campo ----------------

    @Test
    void condicionSimple()
    {
        FilterExpression e = QueryParamsExpressionParser.parse("[estado=ACTIVO]");

        assertThat(e).isEqualTo(FilterExpression.condition(new FilterCondition("estado", FilterOperator.EQ, "ACTIVO")));
    }

    @Test
    void operadorColonYNativo()
    {
        FilterExpression colon = QueryParamsExpressionParser.parse("[precio=gte:100]");
        FilterExpression nativePipe = QueryParamsExpressionParser.parse("[precio=gte|100]");

        assertThat(colon).isEqualTo(nativePipe);
        assertThat(((FilterExpression.Condition) colon).condition().getOperator()).isEqualTo(FilterOperator.GTE);
    }

    @Test
    void multiValorInYBetween()
    {
        FilterExpression in = QueryParamsExpressionParser.parse("[estado=in:ACTIVO,INACTIVO]");
        FilterExpression between = QueryParamsExpressionParser.parse("[precio=between:100,1000]");

        assertThat(((FilterExpression.Condition) in).condition().getOperator()).isEqualTo(FilterOperator.IN);
        assertThat(((FilterExpression.Condition) between).condition().getOperator()).isEqualTo(FilterOperator.BETWEEN);
        assertThat(((FilterExpression.Condition) between).condition().getValue2()).isEqualTo("1000");
    }

    @Test
    void unarios()
    {
        FilterExpression e = QueryParamsExpressionParser.parse("[estado=is_null|]");

        assertThat(((FilterExpression.Condition) e).condition().getOperator()).isEqualTo(FilterOperator.IS_NULL);
    }

    // ---------------- AND OR NOT agrupacion ----------------

    @Test
    void andKeyword()
    {
        FilterExpression e = QueryParamsExpressionParser.parse("[estado=ACTIVO] AND [precio=gte:100]");

        assertThat(e).isEqualTo(FilterExpression.and(
            FilterExpression.condition(new FilterCondition("estado", FilterOperator.EQ, "ACTIVO")),
            FilterExpression.condition(new FilterCondition("precio", FilterOperator.GTE, "100"))));
    }

    @Test
    void orKeywordCaseInsensitive()
    {
        FilterExpression e = QueryParamsExpressionParser.parse("[estado=ACTIVO] or [nombre=like:Mouse]");

        assertThat(e).isInstanceOf(FilterExpression.Or.class);
    }

    @Test
    void notKeyword()
    {
        FilterExpression e = QueryParamsExpressionParser.parse("NOT [estado=ACTIVO]");

        assertThat(e).isEqualTo(FilterExpression.not(
            FilterExpression.condition(new FilterCondition("estado", FilterOperator.EQ, "ACTIVO"))));
    }

    @Test
    void precedenciaAndSobreOr()
    {
        // a OR b AND c  ==  a OR (b AND c)
        FilterExpression e = QueryParamsExpressionParser.parse(
            "[nombre=a] OR [nombre=b] AND [nombre=c]");

        assertThat(e).isEqualTo(FilterExpression.or(
            cond("nombre", FilterOperator.EQ, "a"),
            FilterExpression.and(cond("nombre", FilterOperator.EQ, "b"), cond("nombre", FilterOperator.EQ, "c"))));
    }

    @Test
    void notTieneMayorPrecedenciaQueAnd()
    {
        // NOT a AND b == (NOT a) AND b
        FilterExpression e = QueryParamsExpressionParser.parse("NOT [nombre=a] AND [nombre=b]");

        assertThat(e).isEqualTo(FilterExpression.and(
            FilterExpression.not(cond("nombre", FilterOperator.EQ, "a")),
            cond("nombre", FilterOperator.EQ, "b")));
    }

    @Test
    void parentesisAgrupan()
    {
        // (a OR b) AND c
        FilterExpression e = QueryParamsExpressionParser.parse(
            "([nombre=a] OR [nombre=b]) AND [nombre=c]");

        assertThat(e).isEqualTo(FilterExpression.and(
            FilterExpression.or(cond("nombre", FilterOperator.EQ, "a"), cond("nombre", FilterOperator.EQ, "b")),
            cond("nombre", FilterOperator.EQ, "c")));
    }

    @Test
    void dobleNegacion()
    {
        FilterExpression e = QueryParamsExpressionParser.parse("NOT NOT [estado=ACTIVO]");

        assertThat(e).isEqualTo(FilterExpression.not(FilterExpression.not(cond("estado", FilterOperator.EQ, "ACTIVO"))));
    }

    @Test
    void notSobreAgrupacion()
    {
        FilterExpression e = QueryParamsExpressionParser.parse("NOT ([nombre=a] OR [nombre=b])");

        assertThat(e).isEqualTo(FilterExpression.not(
            FilterExpression.or(cond("nombre", FilterOperator.EQ, "a"), cond("nombre", FilterOperator.EQ, "b"))));
    }

    // ---------------- evaluacion end-to-end ----------------

    @Test
    void ejecucionEnMemoria()
    {
        FilterExpression e = QueryParamsExpressionParser.parse(
            "([nombre=like:Teclado] OR [precio=gte:300]) AND NOT [estado=INACTIVO]");

        List<Producto> result = new InMemoryFilter().filter(PRODUCTOS, e);

        assertThat(result).extracting(Producto::nombre).containsExactly("Teclado", "Monitor", "Teclado Pro");
    }

    @Test
    void xorDerivado()
    {
        String a = "[estado=ACTIVO]";
        String b = "[nombre=like:Teclado]";
        FilterExpression xor = QueryParamsExpressionParser.parse(
            "(" + a + " AND NOT " + b + ") OR (NOT " + a + " AND " + b + ")");

        assertThat(new InMemoryFilter().filter(PRODUCTOS, xor)).extracting(Producto::nombre).containsExactly("Monitor");
    }

    // ---------------- valores: escapes y colisiones ----------------

    @Test
    void valorConPalabrasReservadasYParentesis()
    {
        // dentro de [...] el valor no colisiona con AND/OR/NOT/paren
        FilterExpression e = QueryParamsExpressionParser.parse("[nombre=OR AND NOT (x)]");

        assertThat(((FilterExpression.Condition) e).condition().getValue()).isEqualTo("OR AND NOT (x)");
    }

    @Test
    void valorConCorcheteEscapado()
    {
        FilterExpression e = QueryParamsExpressionParser.parse("[nombre=a\\]b]");

        assertThat(((FilterExpression.Condition) e).condition().getValue()).isEqualTo("a]b");
    }

    @Test
    void valorConEscapePipe()
    {
        FilterExpression e = QueryParamsExpressionParser.parse("[nombre=like|A\\|B]");

        assertThat(((FilterExpression.Condition) e).condition().getValue()).isEqualTo("A|B");
    }

    @Test
    void keywordsNoDentroDeValor()
    {
        // 'AND' dentro de valor no es operador logico
        FilterExpression e = QueryParamsExpressionParser.parse("[nombre=AND]");

        assertThat(((FilterExpression.Condition) e).condition().getValue()).isEqualTo("AND");
    }

    // ---------------- aliases ----------------

    @Test
    void aliasesQueryParams()
    {
        FilterExpression e = QueryParamsExpressionParser.parse(
            "[name=x] OR [name=y]", Map.of("name", "nombre"));

        assertThat(e).isEqualTo(FilterExpression.or(cond("nombre", FilterOperator.EQ, "x"), cond("nombre", FilterOperator.EQ, "y")));
    }

    // ---------------- allowlist ----------------

    @Test
    void allowlistConEntityType()
    {
        FilterExpression ok = QueryParamsExpressionParser.parse(
            "[nombre=x] OR [estado=ACTIVO]", Producto.class);
        assertThat(ok).isNotNull();

        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("[nombre=x] OR [secreto=y]", Producto.class))
            .isInstanceOf(FilterException.class)
            .satisfies(ex -> assertThat(((FilterException) ex).getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void allowlistCampoNoFiltrableEnRamaNot()
    {
        // 'nombre' no tiene @Filterable en esta clase => no filtrable (default-deny)
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse(
                "NOT [nombre=like:x]", QueryParamsExpressionParserTest.class))
            .isInstanceOf(FilterException.class)
            .satisfies(ex -> assertThat(((FilterException) ex).getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    // ---------------- reservados ----------------

    @Test
    void pageSizeSortRechazadosNoOmitidos()
    {
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("[page=1] OR [nombre=x]"))
            .isInstanceOf(FilterException.class)
            .satisfies(ex -> assertThat(((FilterException) ex).getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("[size=20]")).isInstanceOf(FilterException.class);
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("[sort=nombre]")).isInstanceOf(FilterException.class);
    }

    // ---------------- malformado ----------------

    @Test
    void malformado()
    {
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("[nombre=x] AND")).isInstanceOf(FilterException.class);
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("AND [nombre=x]")).isInstanceOf(FilterException.class);
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("([nombre=x]")).isInstanceOf(FilterException.class);
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("[nombre=x")).isInstanceOf(FilterException.class);
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("[nombrex]")).isInstanceOf(FilterException.class);
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("[nombre=]")).isInstanceOf(FilterException.class);
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("[=x]")).isInstanceOf(FilterException.class);
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("nombre=x")).isInstanceOf(FilterException.class);
    }

    @Test
    void malformadoUsaInvalidSyntax()
    {
        assertThatThrownBy(() -> QueryParamsExpressionParser.parse("([nombre=x]"))
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(((FilterException) ex).getCode())
                    .isEqualTo(FilterErrorCode.INVALID_SYNTAX));
    }

    @Test
    void vacioEsAndVacio()
    {
        assertThat(QueryParamsExpressionParser.parse("")).isEqualTo(FilterExpression.and());
        assertThat(QueryParamsExpressionParser.parse("   ")).isEqualTo(FilterExpression.and());
        assertThat(QueryParamsExpressionParser.parse(null)).isEqualTo(FilterExpression.and());
    }

    private static FilterExpression cond(String field, FilterOperator op, Object value)
    {
        return FilterExpression.condition(new FilterCondition(field, op, value));
    }
}
