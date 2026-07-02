package com.bis.tests.exploratory;

import com.bis.tests.config.TestConfig;
import com.bis.tests.util.SftpUploader;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("EXPLORATORY - coupon payments skip weekends")
class CouponWeekendExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("No coupon paid on Sat/Sun; same daily amount resumes on next business day")
    void couponsSkipWeekendsCorrectly() throws Exception {
        Response dateResp = given().when().get("/api/system/date").then().extract().response();
        LocalDate businessDate = LocalDate.parse(dateResp.jsonPath().getString("business_date"));
        System.out.println("Business date: " + businessDate);

        LocalDate bookOpen = businessDate.plusDays(1);
        LocalDate bookClose = businessDate.plusDays(2);
        LocalDate maturity = businessDate.plusDays(40);

        String isin = "WKND" + (System.currentTimeMillis() % 100000000L);
        isin = (isin + "000000000000").substring(0, 12);

        int totalSize = 10000;
        String csv = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isin + ",Weekend Test Corp,Weekend Notes,MYR,1000.00,0.0010,"
                + maturity + "," + totalSize + "," + bookOpen + "," + bookClose + "\n";

        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        String fileName = "BONDS_" + businessDate.format(fileFmt) + "_WK" + (int) (Math.random() * 9000 + 100) + ".csv";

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

        Response a1 = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance #1 (-> bookOpen " + bookOpen + "): " + a1.jsonPath().getString("business_date"));

        Response sub = given()
                .header("X-User-Id", TestConfig.INV_001)
                .contentType("application/json")
                .body("{\"quantity\": " + totalSize + "}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
        System.out.println("Subscribe -> status " + sub.statusCode() + ": " + sub.asPrettyString());

        Response a2 = given().when().post("/api/system/advance-date").then().extract().response();
        System.out.println("advance #2 (-> bookClose " + bookClose + "): " + a2.jsonPath().getString("business_date"));

        Response a3 = given().when().post("/api/system/advance-date").then().extract().response();
        LocalDate dateAfterA3 = LocalDate.parse(a3.jsonPath().getString("business_date"));
        System.out.println("advance #3 (-> " + dateAfterA3 + ", expect ALLOCATED + possible first coupon): "
                + a3.asPrettyString());

        for (int i = 0; i < 5; i++) {
            Response adv = given().when().post("/api/system/advance-date").then().extract().response();
            LocalDate d = LocalDate.parse(adv.jsonPath().getString("business_date"));
            System.out.println("advance (-> " + d + ", " + d.getDayOfWeek() + ")");
        }

        Response coupons = given()
                .header("X-User-Id", TestConfig.INV_001)
                .when()
                .get("/api/v1/portfolio/coupons")
                .then()
                .extract().response();
        System.out.println("Coupon history for INV-001:");
        System.out.println(coupons.asPrettyString());

     
        final Long finalBondId = bondId;
        List<String> paymentDates = coupons.jsonPath()
                .getList("findAll { it.bond_id == " + finalBondId + " }.payment_date", String.class);
        List<Object> amounts = coupons.jsonPath()
                .getList("findAll { it.bond_id == " + finalBondId + " }.amount");

        System.out.println("Payment dates (filtered to this bond only): " + paymentDates);
        System.out.println("Amounts (filtered to this bond only): " + amounts);

        boolean anyWeekendPayment = paymentDates.stream()
                .map(LocalDate::parse)
                .anyMatch(d -> d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY);

        System.out.println("Any payment dated on a weekend: " + anyWeekendPayment + " (should be FALSE)");

        assertThat(anyWeekendPayment)
                .as("No coupon payment should be dated on a Saturday or Sunday")
                .isFalse();

        if (!amounts.isEmpty()) {
            double first = Double.parseDouble(amounts.get(0).toString());
            for (Object amt : amounts) {
                double val = Double.parseDouble(amt.toString());
                assertThat(val)
                        .as("Every daily coupon payment should be the same amount (10000.00)")
                        .isEqualTo(first);
            }
            System.out.println("All coupon amounts consistent at: " + first + " (expected 10000.0)");
        }
    }
}