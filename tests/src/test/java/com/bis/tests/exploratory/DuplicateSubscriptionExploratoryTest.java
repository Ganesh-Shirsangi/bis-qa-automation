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

@DisplayName("EXPLORATORY - duplicate subscription by same investor")
class DuplicateSubscriptionExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("Second subscription from same investor on same bond is rejected, not merged")
    void duplicateSubscriptionIsRejected() throws Exception {
        Response dateResp = given().when().get("/api/system/date").then().extract().response();
        LocalDate businessDate = LocalDate.parse(dateResp.jsonPath().getString("business_date"));
        System.out.println("Business date: " + businessDate);

        LocalDate bookOpen = businessDate.plusDays(1);
        LocalDate bookClose = businessDate.plusDays(5);
        LocalDate maturity = businessDate.plusDays(30);

        String isin = "DUPE" + (System.currentTimeMillis() % 100000000L);
        isin = (isin + "000000000000").substring(0, 12);

        int totalSize = 100000;
        String csv = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isin + ",Dupe Test Corp,Dupe Notes,MYR,1000.00,0.0005,"
                + maturity + "," + totalSize + "," + bookOpen + "," + bookClose + "\n";

        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        String fileName = "BONDS_" + businessDate.format(fileFmt) + "_D" + (int) (Math.random() * 9000 + 100) + ".csv";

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

        Response firstSub = given()
                .header("X-User-Id", TestConfig.INV_001)
                .contentType("application/json")
                .body("{\"quantity\": 10000}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
        System.out.println("First subscription -> status " + firstSub.statusCode() + ": " + firstSub.asPrettyString());

        Response secondSub = given()
                .header("X-User-Id", TestConfig.INV_001)
                .contentType("application/json")
                .body("{\"quantity\": 5000}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
        System.out.println("Second subscription (duplicate) -> status " + secondSub.statusCode()
                + ": " + secondSub.asPrettyString());

        Response portfolio = given()
                .header("X-User-Id", TestConfig.INV_001)
                .when()
                .get("/api/v1/portfolio")
                .then()
                .extract().response();
        System.out.println("INV-001 portfolio after both attempts: " + portfolio.asPrettyString());

        List<Object> bondEntries = portfolio.jsonPath()
                .getList("findAll { it.bond_id == " + bondId + " }");
        System.out.println("Number of portfolio entries for this bond: " + bondEntries.size());

        assertThat(firstSub.statusCode())
                .as("First subscription should succeed")
                .isBetween(200, 299);

        assertThat(secondSub.statusCode())
                .as("Second subscription from the same investor on the same bond should be rejected")
                .isBetween(400, 499);

        assertThat(bondEntries.size())
                .as("Only one subscription/portfolio entry should exist for this investor+bond pair")
                .isEqualTo(1);

        List<Object> quantities = portfolio.jsonPath()
                .getList("findAll { it.bond_id == " + bondId + " }.quantity");
        if (!quantities.isEmpty()) {
            System.out.println("Recorded quantity: " + quantities.get(0) + " (should be 10000, not 5000 or 15000)");
            assertThat(Integer.parseInt(quantities.get(0).toString()))
                    .as("Recorded quantity should match the first (accepted) subscription only")
                    .isEqualTo(10000);
        }
    }
}