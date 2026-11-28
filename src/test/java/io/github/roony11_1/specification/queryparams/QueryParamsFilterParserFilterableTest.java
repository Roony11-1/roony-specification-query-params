package io.github.roony11_1.specification.queryparams;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import io.github.roony11_1.specification.core.exceptions.FilterErrorCode;
import io.github.roony11_1.specification.core.exceptions.FilterException;
import io.github.roony11_1.specification.core.filter.FilterCondition;
import io.github.roony11_1.specification.core.filter.FilterConditions;
import io.github.roony11_1.specification.core.filter.FilterOperator;
import io.github.roony11_1.specification.core.filter.Filterable;
import io.github.roony11_1.specification.core.filter.FilterableModel;
import io.github.roony11_1.specification.core.memory.InMemoryFilter;
import io.github.roony11_1.specification.core.parser.DefaultFilterParser;
import io.github.roony11_1.specification.core.parser.IFilterParser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Paso 5 — overloads aditivos {@code parse(..., entityType, ...)} con
 * allowlist (estrategia hibrida, default-deny) sobre
 * {@link QueryParamsFilterParser}. No rompe las firmas actuales.
 */
class QueryParamsFilterParserFilterableTest
{
    // ---------------- fixtures ----------------

    static class User
    {
        @Filterable
        String name;

        @Filterable(operators = FilterOperator.EQ)
        Integer age;

        @Filterable(externalName = "nombre")
        String displayName;

        @Filterable(operators = {FilterOperator.EQ, FilterOperator.IS_NULL})
        String email;

        @Filterable
        Integer score;

        @Filterable(nested = true)
        Address address;

        String secret; // no filtrable
    }

    static class Address
    {
        @Filterable
        String city;

        String street; // no filtrable
    }

    static class NotFilterable
    {
        String name;
        String secret;
    }

    record Person(@Filterable String name, String secret, @Filterable int age) {}

    static class Member implements FilterableModel
    {
        @Filterable
        String name; // anotado, pero modelo presente => manda

        String role;
        String secret;

        @Override
        public Set<String> filterableFields()
        {
            return Set.of("name", "role");
        }

        @Override
        public Set<FilterOperator> allowedOperators(String field)
        {
            if ("role".equals(field))
                return Set.of(FilterOperator.EQ);

            return FilterableModel.super.allowedOperators(field);
        }

        @Override
        public Map<String, String> aliases()
        {
            return Map.of("nombre", "name");
        }
    }

    // ---------------- nuevos overloads con entityType ----------------

    @Test
    void overloadUnArgumentoEntityType()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "eq:Ricardo"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void overloadConAliases()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("n", "eq:Ricardo"),
            User.class,
            Map.of("n", "name"));

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void overloadConBaseParser()
    {
        IFilterParser base = DefaultFilterParser.withDefaults();

        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "Ricardo"), User.class, Map.of(), base);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    // ---------------- entradas nulas / vacias ----------------

    @Test
    void paramsNullDevuelveCondicionesVacias()
    {
        assertThat(QueryParamsFilterParser.parse(null, User.class).isEmpty()).isTrue();
        assertThat(QueryParamsFilterParser.parse(null, User.class, null).isEmpty()).isTrue();
        assertThat(QueryParamsFilterParser.parse(null, User.class, null,
            DefaultFilterParser.withDefaults()).isEmpty()).isTrue();
    }

    @Test
    void paramsVacioDevuelveCondicionesVacias()
    {
        assertThat(QueryParamsFilterParser.parse(Map.of(), User.class).isEmpty()).isTrue();
    }

    @Test
    void aliasesNullSeTrataComoVacio()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "eq:Ricardo"), User.class, null);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void entityTypeNullLanzaNullPointerException()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(Map.of("name", "x"), (Class<?>) null))
            .isInstanceOf(NullPointerException.class)
            .hasMessageContaining("entityType");

        assertThatThrownBy(() -> QueryParamsFilterParser.parse(Map.of("name", "x"), null, Map.of()))
            .isInstanceOf(NullPointerException.class)
            .hasMessageContaining("entityType");

        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("name", "x"), null, Map.of(), DefaultFilterParser.withDefaults()))
            .isInstanceOf(NullPointerException.class)
            .hasMessageContaining("entityType");
    }

    @Test
    void baseParserNullLanzaNullPointerException()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("name", "x"), User.class, Map.of(), null))
            .isInstanceOf(NullPointerException.class)
            .hasMessageContaining("parser");
    }

    @Test
    void baseParserNullLanzaNullPointerExceptionAunSinParams()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            null, User.class, null, null))
            .isInstanceOf(NullPointerException.class);
    }

    // ---------------- default-deny ----------------

    @Test
    void defaultDenySinFilterableNiFilterableModel()
    {
        // sin anotacion ni modelo => nada filtrable
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("name", "eq:Ricardo"), NotFilterable.class))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void defaultDenyMapaVacioPeroEntidadSinDeclaraciones()
    {
        assertThat(QueryParamsFilterParser.parse(Map.of(), NotFilterable.class).isEmpty()).isTrue();
    }

    @Test
    void campoNoDeclaradoRechazadoConInvalidField()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("secret", "eq:x"), User.class))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void nombreMalEscritoRechazadoConInvalidField()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("nmae", "eq:Ricardo"), User.class)) // typo
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void noSeEnumeraAlClienteLaAllowlist()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("secret", "eq:x"), User.class))
            .isInstanceOf(FilterException.class)
            .hasMessageNotContaining("name")
            .hasMessageNotContaining("email")
            .hasMessageNotContaining("address");
    }

    @Test
    void valorVacioSobreCampoNoFiltrableRechaza()
    {
        // orden: check de campo antes que raw vacio => sin condicion no salta allowlist
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("secret", ""), User.class))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    // ---------------- operadores por campo ----------------

    @Test
    void operadorNoPermitidoRechazadoConInvalidOperator()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("age", "gte:18"), User.class)) // age => EQ only
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_OPERATOR));
    }

    @Test
    void eqPermitidoEnCampoRestringido()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("age", "eq:18"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("age", FilterOperator.EQ, "18"));
    }

    @Test
    void sinLikeCuandoNoEstaPermitido()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("age", "like:1"), User.class))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_OPERATOR));
    }

    @Test
    void operadorUnarioIsNullPermitidoSoloSiDeclarado()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("email", "is_null:true"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("email", FilterOperator.IS_NULL, null));
    }

    @Test
    void operadorUnarioNoPermitidoRechazado()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("age", "is_null:true"), User.class)) // age => EQ only
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_OPERATOR));
    }

    @Test
    void operadorNormalizadoNeqEqualsCaseInsensitive()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "NEQ:Ricardo"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.NE, "Ricardo"));
    }

    @Test
    void betweenPermitido()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("score", "between:1,10"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("score", FilterOperator.BETWEEN, "1", "10"));
    }

    @Test
    void inPermitido()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "in:Ricardo,Ana"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.IN, "Ricardo,Ana"));
    }

    // ---------------- sintaxis ----------------

    @Test
    void operadorConDosPuntosYPipe()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "eq:Ricardo"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));

        FilterConditions pipe = QueryParamsFilterParser.parse(
            Map.of("name", "eq|Ricardo"), User.class);

        assertThat(pipe.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void valorSimpleEsIgualdad()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "Ricardo"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void valorVacioOSinValorNoGeneraCondicion()
    {
        Map<String, String> params = new HashMap<>();
        params.put("name", "");

        assertThat(QueryParamsFilterParser.parse(params, User.class).isEmpty()).isTrue();
    }

    // ---------------- page / size / sort ----------------

    @Test
    void pageSizeSortExcluidos()
    {
        Map<String, String> params = new HashMap<>();
        params.put("page", "0");
        params.put("size", "20");
        params.put("sort", "name");
        params.put("name", "eq:Ricardo");

        FilterConditions conditions = QueryParamsFilterParser.parse(params, User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void soloPageSizeSortDevuelveVacio()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("page", "0", "size", "20", "sort", "name"), User.class);

        assertThat(conditions.isEmpty()).isTrue();
    }

    @Test
    void pageSizeSortNoSeReabrenPorAlias()
    {
        Map<String, String> params = new HashMap<>();
        params.put("page", "0");
        params.put("size", "20");
        params.put("sort", "name");

        // alias que intentaria reabrir claves reservadas
        Map<String, String> aliases = Map.of(
            "page", "name",
            "size", "name",
            "sort", "name");

        FilterConditions conditions = QueryParamsFilterParser.parse(params, User.class, aliases);

        assertThat(conditions.isEmpty()).isTrue();
    }

    @Test
    void aliasAReservadoNoReabre()
    {
        // clave no reservada -> alias a 'page' => 'page' no es filtrable
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("p", "eq:x"), User.class, Map.of("p", "page")))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    // ---------------- orden post-alias / alias ----------------

    @Test
    void queryParamsAliasSeAplicaAntesDeLaAllowlist()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("n", "eq:Ricardo"),
            User.class,
            Map.of("n", "name"));

        // campo emitido = nombre interno
        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void aliasNoAbreCampoNoDeclarado()
    {
        // alias a campo no filtrable => sigue rechazado
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("x", "eq:y"), User.class, Map.of("x", "secret")))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void aliasNoAbreCampoInexistente()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("x", "eq:y"), User.class, Map.of("x", "noExiste")))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void filterableExternalName()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("nombre", "eq:Ricardo"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("displayName", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void filterableExternalNameNoBurla()
    {
        // el nombre interno sigue siendo valido; el alias no abre otros campos
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("displayName", "eq:Ricardo"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("displayName", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void filterableModelAliasesSeEncadenanConQueryParamsAliases()
    {
        // query-params alias 'n' -> 'nombre' (externalName del modelo) ; FilterableModel.aliases 'nombre'->'name'
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("n", "eq:Ricardo"),
            Member.class,
            Map.of("n", "nombre"));

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void filterableModelAliasesAplicadas()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("nombre", "eq:Ricardo"), Member.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    // ---------------- estrategia hibrida @Filterable + FilterableModel ----------------

    @Test
    void hibridoAnotacionFuentePrimaria()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "eq:Ricardo", "displayName", "eq:R"), User.class);

        assertThat(conditions.getConditions()).containsExactlyInAnyOrder(
            new FilterCondition("name", FilterOperator.EQ, "Ricardo"),
            new FilterCondition("displayName", FilterOperator.EQ, "R")
        );
    }

    @Test
    void filterableModelPresenteMandaSobreAnotacion()
    {
        // 'name' anotado con @Filterable y listado en el modelo; role solo en el modelo
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("role", "eq:ADMIN"), Member.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("role", FilterOperator.EQ, "ADMIN"));
    }

    @Test
    void filterableModelNoAmpliaConAnotacion()
    {
        // 'secret' con @Filterable no existiria; aqui 'secret' no listado y modelo presente => rechazado
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("secret", "eq:x"), Member.class))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void filterableModelOperadoresPorCampo()
    {
        FilterConditions ok = QueryParamsFilterParser.parse(
            Map.of("role", "eq:ADMIN"), Member.class);

        assertThat(ok.getConditions())
            .containsExactly(new FilterCondition("role", FilterOperator.EQ, "ADMIN"));

        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("role", "like:ADM"), Member.class)) // role => EQ only
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_OPERATOR));
    }

    @Test
    void filterableModelNoneNadaFiltrable()
    {
        // entidad que implementa FilterableModel con vacio => nada filtrable
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("name", "eq:x"), EmptyModel.class))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    static class EmptyModel implements FilterableModel
    {
        String name;

        @Override
        public Set<String> filterableFields()
        {
            return Set.of();
        }
    }

    // ---------------- nested a.b ----------------

    @Test
    void nestedAbPermitidoConNestedYFilterableEnTipoAnidado()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("address.city", "eq:Madrid"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("address.city", FilterOperator.EQ, "Madrid"));
    }

    @Test
    void nestedBRequiereFilterableEnTipoAnidado()
    {
        // address nested=true, pero 'street' no es filtrable en Address => a.b rechazado
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("address.street", "eq:x"), User.class))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void raizFiltrableNoImplicaAb()
    {
        // score es filtrable pero no nested; score.x no
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("score.x", "eq:1"), User.class))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void nestedConOperadoresDelCampoHoja()
    {
        // city => todos los operadores; email... usar address.city con eq
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("address.city", "in:Madrid,Barcelona"), User.class);

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("address.city", FilterOperator.IN, "Madrid,Barcelona"));
    }

    // ---------------- records ----------------

    @Test
    void recordsFuncionan()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "eq:Ricardo", "age", "gte:18"), Person.class);

        assertThat(conditions.getConditions()).containsExactlyInAnyOrder(
            new FilterCondition("name", FilterOperator.EQ, "Ricardo"),
            new FilterCondition("age", FilterOperator.GTE, "18")
        );
    }

    @Test
    void recordCampoNoAnotadoRechazado()
    {
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("secret", "eq:x"), Person.class))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    // ---------------- baseParser custom ----------------

    @Test
    void baseParserCustomSeReusaYAllowlistSeAplicaEncima()
    {
        IFilterParser base = new IFilterParser()
        {
            @Override
            public Optional<FilterCondition> parse(String field, String rawValue)
            {
                return Optional.of(new FilterCondition(field, FilterOperator.EQ, rawValue));
            }
        };

        // campo no filtrable sigue rechazado aunque base devolveria condicion
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("secret", "x"), User.class, Map.of(), base))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));

        // campo filtrable + operador permitido pasa
        FilterConditions ok = QueryParamsFilterParser.parse(
            Map.of("name", "Ricardo"), User.class, Map.of(), base);

        assertThat(ok.getConditions())
            .containsExactly(new FilterCondition("name", FilterOperator.EQ, "Ricardo"));
    }

    @Test
    void baseParserCustomOperadorNoPermitidoRechazado()
    {
        IFilterParser baseLike = (field, rawValue) ->
            Optional.of(new FilterCondition(field, FilterOperator.LIKE, rawValue));

        // age => EQ only; base devuelve LIKE => INVALID_OPERATOR
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("age", "1"), User.class, Map.of(), baseLike))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_OPERATOR));
    }

    @Test
    void baseParserCustomOptionalVacioNoGeneraCondicionPeroCheckDeCampoSeAplica()
    {
        IFilterParser emptyBase = (field, rawValue) -> Optional.empty();

        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "x"), User.class, Map.of(), emptyBase);

        assertThat(conditions.isEmpty()).isTrue();

        // check de campo no se salta aunque base devuelva empty
        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("secret", "x"), User.class, Map.of(), emptyBase))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_FIELD));
    }

    @Test
    void baseParserCustomPropagaFilterException()
    {
        IFilterParser failing = (field, rawValue) ->
        {
            throw new FilterException(FilterErrorCode.INVALID_VALUE, field, "boom");
        };

        assertThatThrownBy(() -> QueryParamsFilterParser.parse(
            Map.of("name", "x"), User.class, Map.of(), failing))
            .isInstanceOf(FilterException.class)
            .isInstanceOfSatisfying(FilterException.class, ex ->
                assertThat(ex.getCode()).isEqualTo(FilterErrorCode.INVALID_VALUE));
    }

    // ---------------- integracion con InMemoryFilter / FilterConditions ----------------

    @Test
    void integracionConInMemoryFilter()
    {
        User ricardo = new User();
        ricardo.name = "Ricardo";
        ricardo.age = 30;
        ricardo.address = new Address();
        ricardo.address.city = "Madrid";

        User ana = new User();
        ana.name = "Ana";
        ana.age = 25;
        ana.address = new Address();
        ana.address.city = "Barcelona";

        List<User> items = List.of(ricardo, ana);

        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "eq:Ricardo", "address.city", "eq:Madrid"),
            User.class);

        List<User> result = new InMemoryFilter().filter(items, conditions);

        assertThat(result).containsExactly(ricardo);
    }

    @Test
    void integracionConInMemoryFilterRecord()
    {
        Person ricardo = new Person("Ricardo", "s", 30);
        Person ana = new Person("Ana", "s", 25);

        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("age", "gte:18", "name", "eq:Ricardo"), Person.class);

        List<Person> result = new InMemoryFilter().filter(List.of(ricardo, ana), conditions);

        assertThat(result).containsExactly(ricardo);
    }

    @Test
    void resultadoEsFilterConditionsIntegrable()
    {
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("name", "in:Ricardo,Ana", "page", "0"), User.class);

        assertThat(conditions).isInstanceOf(FilterConditions.class);
        assertThat(conditions.size()).isEqualTo(1);
        assertThat(conditions.getConditions().get(0).getField()).isEqualTo("name");
        assertThat(conditions.getConditions().get(0).getOperator()).isEqualTo(FilterOperator.IN);
    }

    // ---------------- firmas actuales intactas ----------------

    @Test
    void firmasActualesSiguenPermitiendoTodo()
    {
        // sin entityType: campo no declarado sigue permitido (no breaking)
        FilterConditions conditions = QueryParamsFilterParser.parse(
            Map.of("cualquierCampo", "eq:x"));

        assertThat(conditions.getConditions())
            .containsExactly(new FilterCondition("cualquierCampo", FilterOperator.EQ, "x"));
    }
}
