package com.bis.tests.exploratory;

import com.bis.tests.config.TestConfig;
import com.bis.tests.util.SftpUploader;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("EXPLORATORY - invalid subscription quantity")
class InvalidQuantityExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("Zero, negative, and non-integer quantities are all rejected")
    void invalidQuantitiesAreRejected() throws Exception {
        Response dateResp = given().when().get("/api/system/date").then().extract().response();
        LocalDate businessDate = LocalDate.parse(dateResp.jsonPath().getString("business_date"));
        System.out.println("Business date: " + businessDate);

        LocalDate bookOpen = businessDate.plusDays(1);
        LocalDate bookClose = businessDate.plusDays(10);
        LocalDate maturity = businessDate.plusDays(30);

        String isin = "QTY0" + (System.currentTimeMillis() % 100000000L);
        isin = (isin + "000000000000").substring(0, 12);

        int totalSize = 100000;
        String csv = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isin + ",Qty Test Corp,Qty Notes,MYR,1000.00,0.0005,"
                + maturity + "," + totalSize + "," + bookOpen + "," + bookClose + "\n";

        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        String fileName = "BONDS_" + businessDate.format(fileFmt) + "_Q" + (int) (Math.random() * 9000 + 100) + ".csv";

        System.out.println("Uploading: " + fileName);
        System.out.println(csv);
        SftpUploader.upload(fileName, csv);

        String finalIsin = isin;
        Long bondId = null;
        for (int i = 0; i < 10 && bondId == null; i++) {
            Thread.sleep(1000);
            Response listResp = given().when().get("/api/v1/bonds").then().extract().response();
            if (listResp.asString().contains(finalIsin)) {
                List<Object> ids = listResp.jsonPath().getList("findAll { it.isin == '" + finalIsin + "' }.id");
                if (!ids.isEmpty()) {
                    bondId = Long.valueOf(ids.get(0).toString());
                }
            }
        }
        System.out.println("Bond created with id: " + bondId);
        assertThat(bondId).as("Bond should have been created from upload").isNotNull();

        Response advance1 = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date #1: " + advance1.asPrettyString());

        Response bondAtOpen = given().when().get("/api/v1/bonds/" + bondId).then().extract().response();
        System.out.println("Bond status at open: " + bondAtOpen.jsonPath().getString("status"));

        Response subZero = subscribeRaw(bondId, TestConfig.INV_001, "0");
        System.out.println("quantity=0 -> status " + subZero.statusCode() + ": " + subZero.asPrettyString());

        Response subNegative = subscribeRaw(bondId, TestConfig.INV_002, "-100");
        System.out.println("quantity=-100 -> status " + subNegative.statusCode() + ": " + subNegative.asPrettyString());

        Response subFraction = subscribeRaw(bondId, TestConfig.INV_003, "50.5");
        System.out.println("quantity=50.5 -> status " + subFraction.statusCode() + ": " + subFraction.asPrettyString());

        Response portfolio1 = given().header("X-User-Id", TestConfig.INV_001)
                .when().get("/api/v1/portfolio").then().extract().response();
        Response portfolio2 = given().header("X-User-Id", TestConfig.INV_002)
                .when().get("/api/v1/portfolio").then().extract().response();
        Response portfolio3 = given().header("X-User-Id", TestConfig.INV_003)
                .when().get("/api/v1/portfolio").then().extract().response();

        List<Object> entries1 = portfolio1.jsonPath().getList("findAll { it.bond_id == " + bondId + " }");
        List<Object> entries2 = portfolio2.jsonPath().getList("findAll { it.bond_id == " + bondId + " }");
        List<Object> entries3 = portfolio3.jsonPath().getList("findAll { it.bond_id == " + bondId + " }");

        System.out.println("INV-001 entries for this bond (qty=0 attempt): " + entries1.size());
        System.out.println("INV-002 entries for this bond (qty=-100 attempt): " + entries2.size());
        System.out.println("INV-003 entries for this bond (qty=50.5 attempt): " + entries3.size());

        assertThat(subZero.statusCode()).as("quantity=0 should be rejected").isBetween(400, 499);
        assertThat(subNegative.statusCode()).as("quantity=-100 should be rejected").isBetween(400, 499);
        assertThat(subFraction.statusCode()).as("quantity=50.5 should be rejected").isBetween(400, 499);

        assertThat(entries1).as("No subscription should be created for quantity=0").isEmpty();
        assertThat(entries2).as("No subscription should be created for quantity=-100").isEmpty();
        assertThat(entries3).as("No subscription should be created for quantity=50.5").isEmpty();
    }

    private Response subscribeRaw(Long bondId, String investorId, String rawQuantity) {
        return given()
                .header("X-User-Id", investorId)
                .contentType("application/json")
                .body("{\"quantity\": " + rawQuantity + "}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
    }
}