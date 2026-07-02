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

import static io.restassured.RestAssured.given;

@DisplayName("EXPLORATORY - full lifecycle coupon payment value")
class CouponLifecycleExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("Bond goes PENDING->OPEN->ALLOCATED and pays correct daily coupon")
    void fullLifecycleCouponCheck() throws Exception {
        Response dateResp = given().when().get("/api/system/date").then().extract().response();
        System.out.println("Current business date response: " + dateResp.asPrettyString());
        LocalDate businessDate = LocalDate.parse(dateResp.jsonPath().getString("business_date"));
        System.out.println("Parsed business date: " + businessDate);

        LocalDate bookOpen = businessDate.plusDays(1);
        LocalDate bookClose = businessDate.plusDays(2);
        LocalDate maturity = businessDate.plusDays(30);

        String isin = "COUP" + (System.currentTimeMillis() % 100000000L);
        isin = (isin + "000000000000").substring(0, 12);

        int totalSize = 33333;
        String csv = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isin + ",Coupon Test Corp,Coupon Lifecycle Notes,MYR,1000.00,0.0005,"
                + maturity + "," + totalSize + "," + bookOpen + "," + bookClose + "\n";

        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        String fileName = "BONDS_" + businessDate.format(fileFmt) + "_C" + (int) (Math.random() * 9000 + 100) + ".csv";

        System.out.println("Uploading: " + fileName);
        System.out.println(csv);
        SftpUploader.upload(fileName, csv);

        String finalIsin = isin;
        Long bondId = null;
        for (int i = 0; i < 10 && bondId == null; i++) {
            Thread.sleep(1000);
            Response listResp = given().when().get("/api/v1/bonds").then().extract().response();
            if (listResp.asString().contains(finalIsin)) {
                java.util.List<Object> ids = listResp.jsonPath().getList("findAll { it.isin == '" + finalIsin + "' }.id");
                if (!ids.isEmpty()) {
                    bondId = Long.valueOf(ids.get(0).toString());
                }
            }
        }
        System.out.println("Bond created with id: " + bondId);

        Response advance1 = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date #1 response: " + advance1.asPrettyString());

        Response bondAfterOpen = given().when().get("/api/v1/bonds/" + bondId).then().extract().response();
        System.out.println("Bond after advance #1: " + bondAfterOpen.asPrettyString());

        Response subscribeResp = given()
                .header("X-User-Id", TestConfig.INV_001)
                .contentType("application/json")
                .body("{\"quantity\": " + totalSize + "}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
        System.out.println("Subscribe response status: " + subscribeResp.statusCode());
        System.out.println("Subscribe response body: " + subscribeResp.asPrettyString());

        Response advance2 = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date #2 response: " + advance2.asPrettyString());

        Response advance3 = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date #3 response: " + advance3.asPrettyString());

        Response bondAfterAllocation = given().when().get("/api/v1/bonds/" + bondId).then().extract().response();
        System.out.println("Bond after advance #3 (expect ALLOCATED): " + bondAfterAllocation.asPrettyString());

        Response couponsResp = given()
                .header("X-User-Id", TestConfig.INV_001)
                .when()
                .get("/api/v1/portfolio/coupons")
                .then()
                .extract().response();
        System.out.println("Coupons response status: " + couponsResp.statusCode());
        System.out.println("Coupons response body: " + couponsResp.asPrettyString());

        System.out.println("EXPECTED daily coupon (if fully allocated 33333): 16666.50");
    }
}