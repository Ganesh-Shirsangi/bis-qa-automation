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

@DisplayName("EXPLORATORY - subscription outside book window")
class SubscriptionWindowExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("Subscriptions before bookOpenDate and after bookCloseDate are rejected; within window succeeds")
    void subscriptionOutsideWindowIsRejected() throws Exception {
        Response dateResp = given().when().get("/api/system/date").then().extract().response();
        LocalDate businessDate = LocalDate.parse(dateResp.jsonPath().getString("business_date"));
        System.out.println("Business date: " + businessDate);

        LocalDate bookOpen = businessDate.plusDays(2);
        LocalDate bookClose = businessDate.plusDays(3);
        LocalDate maturity = businessDate.plusDays(30);

        String isin = "WNDW" + (System.currentTimeMillis() % 100000000L);
        isin = (isin + "000000000000").substring(0, 12);

        int totalSize = 100000;
        String csv = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isin + ",Window Test Corp,Window Notes,MYR,1000.00,0.0005,"
                + maturity + "," + totalSize + "," + bookOpen + "," + bookClose + "\n";

        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        String fileName = "BONDS_" + businessDate.format(fileFmt) + "_W" + (int) (Math.random() * 9000 + 100) + ".csv";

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

        Response advanceToDayBeforeOpen = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date (-> " + businessDate.plusDays(1) + ", one day before bookOpen): "
                + advanceToDayBeforeOpen.asPrettyString());

        Response bondBeforeOpen = given().when().get("/api/v1/bonds/" + bondId).then().extract().response();
        System.out.println("Bond status before bookOpen: " + bondBeforeOpen.jsonPath().getString("status"));

        Response subBeforeOpen = given()
                .header("X-User-Id", TestConfig.INV_001)
                .contentType("application/json")
                .body("{\"quantity\": 1000}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
        System.out.println("Subscribe BEFORE bookOpen -> status " + subBeforeOpen.statusCode()
                + ": " + subBeforeOpen.asPrettyString());

        Response advanceToOpen = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date (-> " + bookOpen + ", bookOpenDate): " + advanceToOpen.asPrettyString());

        Response bondAtOpen = given().when().get("/api/v1/bonds/" + bondId).then().extract().response();
        System.out.println("Bond status at bookOpen: " + bondAtOpen.jsonPath().getString("status"));

        Response subWithinWindow = given()
                .header("X-User-Id", TestConfig.INV_002)
                .contentType("application/json")
                .body("{\"quantity\": 1000}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
        System.out.println("Subscribe WITHIN window -> status " + subWithinWindow.statusCode()
                + ": " + subWithinWindow.asPrettyString());

        Response advanceToClose = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date (-> " + bookClose + ", bookCloseDate): " + advanceToClose.asPrettyString());

        Response advancePastClose = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance-date (-> " + bookClose.plusDays(1) + ", one day after bookClose): "
                + advancePastClose.asPrettyString());

        Response bondAfterClose = given().when().get("/api/v1/bonds/" + bondId).then().extract().response();
        System.out.println("Bond status after bookClose: " + bondAfterClose.jsonPath().getString("status"));

        Response subAfterClose = given()
                .header("X-User-Id", TestConfig.INV_003)
                .contentType("application/json")
                .body("{\"quantity\": 1000}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
        System.out.println("Subscribe AFTER bookClose -> status " + subAfterClose.statusCode()
                + ": " + subAfterClose.asPrettyString());

        assertThat(subBeforeOpen.statusCode())
                .as("Subscription one day before bookOpenDate should be rejected")
                .isBetween(400, 499);

        assertThat(subWithinWindow.statusCode())
                .as("Subscription within the book window should succeed")
                .isBetween(200, 299);

        assertThat(subAfterClose.statusCode())
                .as("Subscription one day after bookCloseDate should be rejected")
                .isBetween(400, 499);
    }
}