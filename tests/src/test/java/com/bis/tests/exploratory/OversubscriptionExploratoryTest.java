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

@DisplayName("EXPLORATORY - oversubscription proportional allocation")
class OversubscriptionExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("Three oversubscribed investors get correct proportional floor allocation")
    void oversubscriptionProducesCorrectProportionalAllocation() throws Exception {
        Response dateResp = given().when().get("/api/system/date").then().extract().response();
        LocalDate businessDate = LocalDate.parse(dateResp.jsonPath().getString("business_date"));
        System.out.println("Business date: " + businessDate);

        LocalDate bookOpen = businessDate.plusDays(1);
        LocalDate bookClose = businessDate.plusDays(2);
        LocalDate maturity = businessDate.plusDays(30);

        String isin = "OVER" + (System.currentTimeMillis() % 100000000L);
        isin = (isin + "000000000000").substring(0, 12);

        int totalSize = 100000;
        String csv = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isin + ",Oversub Test Corp,Oversub Notes,MYR,1000.00,0.0005,"
                + maturity + "," + totalSize + "," + bookOpen + "," + bookClose + "\n";

        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        String fileName = "BONDS_" + businessDate.format(fileFmt) + "_O" + (int) (Math.random() * 9000 + 100) + ".csv";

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

        subscribe(bondId, TestConfig.INV_001, 40000);
        subscribe(bondId, TestConfig.INV_002, 30000);
        subscribe(bondId, TestConfig.INV_003, 50000);

        Response advance2 = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date #2: " + advance2.asPrettyString());

        Response advance3 = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date #3: " + advance3.asPrettyString());

        Response bondAfter = given().when().get("/api/v1/bonds/" + bondId).then().extract().response();
        System.out.println("Bond after allocation: " + bondAfter.asPrettyString());
        assertThat(bondAfter.jsonPath().getString("status"))
                .as("Bond should be ALLOCATED after book close")
                .isEqualTo("ALLOCATED");

        int allocInv001 = getAllocatedQuantity(TestConfig.INV_001, bondId);
        int allocInv002 = getAllocatedQuantity(TestConfig.INV_002, bondId);
        int allocInv003 = getAllocatedQuantity(TestConfig.INV_003, bondId);

        System.out.println("INV-001 allocated: " + allocInv001 + " (expected 33333)");
        System.out.println("INV-002 allocated: " + allocInv002 + " (expected 25000)");
        System.out.println("INV-003 allocated: " + allocInv003 + " (expected 41666)");
        System.out.println("Total allocated: " + (allocInv001 + allocInv002 + allocInv003) + " (expected 99999, totalSize 100000)");

        assertThat(allocInv001).isEqualTo(33333);
        assertThat(allocInv002).isEqualTo(25000);
        assertThat(allocInv003).isEqualTo(41666);
        assertThat(allocInv001 + allocInv002 + allocInv003)
                .as("Total allocated should be 99999 due to floor rounding (1 unit remainder unallocated)")
                .isEqualTo(99999);
    }

    private void subscribe(Long bondId, String investorId, int quantity) {
        Response resp = given()
                .header("X-User-Id", investorId)
                .contentType("application/json")
                .body("{\"quantity\": " + quantity + "}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
        System.out.println("Subscribe " + investorId + " qty=" + quantity
                + " -> status " + resp.statusCode() + ": " + resp.asPrettyString());
    }

    private int getAllocatedQuantity(String investorId, Long bondId) {
        Response resp = given()
                .header("X-User-Id", investorId)
                .when()
                .get("/api/v1/portfolio")
                .then()
                .extract().response();
        System.out.println("Portfolio for " + investorId + ": " + resp.asPrettyString());

        List<Object> matches = resp.jsonPath()
                .getList("findAll { it.bond_id == " + bondId + " }.allocated_quantity");
        if (matches.isEmpty()) {
            return -1;
        }
        return Integer.parseInt(matches.get(0).toString());
    }
}