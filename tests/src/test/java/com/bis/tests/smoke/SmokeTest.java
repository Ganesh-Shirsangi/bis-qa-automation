package com.bis.tests.smoke;

import com.bis.tests.config.TestConfig;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Smoke tests - stack connectivity")
class SmokeTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("System date endpoint is reachable and returns a business_date")
    void systemDateEndpointReachable() {
        Response response = given()
                .when()
                .get("/api/system/date")
                .then()
                .statusCode(200)
                .extract().response();

        assertThat(response.jsonPath().getString("business_date")).isNotBlank();
    }

    @Test
    @DisplayName("v1 bonds list endpoint is reachable")
    void v1BondsListReachable() {
        given().when().get("/api/v1/bonds").then().statusCode(200);
    }

    @Test
    @DisplayName("v2 bonds list endpoint is reachable")
    void v2BondsListReachable() {
        given().when().get("/api/v2/bonds").then().statusCode(200);
    }
}