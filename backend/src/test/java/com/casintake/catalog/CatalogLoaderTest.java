package com.casintake.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for CatalogLoader. No Spring context — a plain ObjectMapper is enough.
 *
 * <p>All happy-path tests load the real {@code field_catalog.json} from disk via
 * {@link CatalogTestSupport#REAL_CATALOG}, so they always reflect what the pipeline
 * will actually read at runtime.  Failure-scenario tests use small fixture files
 * kept in {@code src/test/resources/fixtures/}.
 */
class CatalogLoaderTest {

    private CatalogLoader loader;

    @BeforeEach
    void setUp() {
        loader = new CatalogLoader(new ObjectMapper());
    }

    // ── fixture helper ────────────────────────────────────────────────────────

    private Path fixture(String name) throws URISyntaxException {
        var url = getClass().getClassLoader().getResource("fixtures/" + name);
        assertThat(url).as("fixture fixtures/%s must exist in src/test/resources/", name).isNotNull();
        return Path.of(url.toURI());
    }

    // ── happy-path tests (real catalog) ───────────────────────────────────────

    @Test
    void loadsCatalogVersion() throws Exception {
        assertThat(loader.load(CatalogTestSupport.REAL_CATALOG).catalogVersion()).isEqualTo("1.0");
    }

    @Test
    void loadsAllSixteenFields() throws Exception {
        assertThat(loader.load(CatalogTestSupport.REAL_CATALOG).fields()).hasSize(16);
    }

    @Test
    void loadsAllFourSections() throws Exception {
        assertThat(loader.load(CatalogTestSupport.REAL_CATALOG).sections()).hasSize(4);
    }

    @Test
    void confidenceLevels_loadedFromCatalog() throws Exception {
        // The allowed confidence values must come from the catalog, not from code.
        assertThat(loader.load(CatalogTestSupport.REAL_CATALOG).confidenceLevels())
                .containsExactly("high", "medium", "low");
    }

    @Test
    void fieldById_returnsPresentForKnownId() throws Exception {
        assertThat(loader.load(CatalogTestSupport.REAL_CATALOG).field("patient_sex")).isPresent();
    }

    @Test
    void fieldById_returnsCorrectTypeAndOptions() throws Exception {
        CatalogField sex = loader.load(CatalogTestSupport.REAL_CATALOG)
                .field("patient_sex").orElseThrow();
        assertThat(sex.type()).isEqualTo(FieldType.CODED);
        assertThat(sex.options()).extracting(FieldOption::code)
                .containsExactlyInAnyOrder("male", "female");
    }

    @Test
    void fieldById_returnsEmptyForUnknownId() throws Exception {
        assertThat(loader.load(CatalogTestSupport.REAL_CATALOG).field("no_such_field")).isEmpty();
    }

    @Test
    void fieldIndex_containsAllFields() throws Exception {
        var index = loader.load(CatalogTestSupport.REAL_CATALOG).fieldIndex();
        assertThat(index).hasSize(16);
        assertThat(index).containsKeys(
                "patient_initials", "suspect_drug_name",
                "seriousness_criteria", "concomitant_drugs");
    }

    @Test
    void codedMultiField_deserializesOptionsCorrectly() throws Exception {
        CatalogField serious = loader.load(CatalogTestSupport.REAL_CATALOG)
                .field("seriousness_criteria").orElseThrow();
        assertThat(serious.type()).isEqualTo(FieldType.CODED_MULTI);
        assertThat(serious.options()).extracting(FieldOption::code)
                .contains("death", "hospitalization", "none");
    }

    @Test
    void stringListField_hasEmptyOptions() throws Exception {
        CatalogField terms = loader.load(CatalogTestSupport.REAL_CATALOG)
                .field("event_terms").orElseThrow();
        assertThat(terms.type()).isEqualTo(FieldType.STRING_LIST);
        assertThat(terms.options()).isEmpty();
    }

    @Test
    void fieldWithValidation_exposesConstraints() throws Exception {
        // min/max are Double so fractional bounds (e.g. 0.25 mg) are not truncated.
        CatalogField age = loader.load(CatalogTestSupport.REAL_CATALOG)
                .field("patient_age_years").orElseThrow();
        assertThat(age.type()).isEqualTo(FieldType.INTEGER);
        assertThat(age.validation()).isNotNull();
        assertThat(age.validation().min()).isEqualTo(0.0);
        assertThat(age.validation().max()).isEqualTo(120.0);
    }

    // ── failure tests (fixtures) ──────────────────────────────────────────────

    @Test
    void missingFile_throwsIOException() {
        assertThatThrownBy(() -> loader.load(Path.of("does-not-exist.json")))
                .isInstanceOf(IOException.class);
    }

    @Test
    void invalidJson_throwsIOException() throws Exception {
        Path bad = fixture("invalid.json");
        assertThatThrownBy(() -> loader.load(bad))
                .isInstanceOf(IOException.class);
    }

    @Test
    void missingFieldsArray_throwsIllegalArgumentException() throws Exception {
        Path noFields = fixture("no-fields.json");
        assertThatThrownBy(() -> loader.load(noFields))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("defines no fields");
    }
}
