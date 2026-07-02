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

@DisplayName("EXPLORATORY - maturity payout and post-maturity state")
class MaturityExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("Bond reaches MATURED, pays correct principal, and stops paying coupons afterward")
    void maturityPayoutAndPostMaturityState() throws Exception {
        Response dateResp = given().when().get("/api/system/date").then().extract().response();
        LocalDate businessDate = LocalDate.parse(dateResp.jsonPath().getString("business_date"));
        System.out.println("Business date: " + businessDate);

        LocalDate bookOpen = businessDate.plusDays(1);
        LocalDate bookClose = businessDate.plusDays(2);
        LocalDate maturity = businessDate.plusDays(5);

        String isin = "MATR" + (System.currentTimeMillis() % 100000000L);
        isin = (isin + "000000000000").substring(0, 12);

        int totalSize = 5000;
        double faceValue = 1000.00;
        String csv = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isin + ",Maturity Test Corp,Maturity Notes,MYR," + faceValue + ",0.0002,"
                + maturity + "," + totalSize + "," + bookOpen + "," + bookClose + "\n";

        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        String fileName = "BONDS_" + businessDate.format(fileFmt) + "_M" + (int) (Math.random() * 9000 + 100) + ".csv";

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

        given().when().post("/api/system/advance-date").then().extract().response();
        Response sub = given()
                .header("X-User-Id", TestConfig.INV_001)
                .contentType("application/json")
                .body("{\"quantity\": " + totalSize + "}")
                .when()
                .post("/api/v1/bonds/" + bondId + "/subscribe")
                .then()
                .extract().response();
        System.out.println("Subscribe -> status " + sub.statusCode() + ": " + sub.asPrettyString());

        String lastStatus = null;
        for (int i = 0; i < 12; i++) {
            Response adv = given().when().post("/api/system/advance-date").then().extract().response();
            LocalDate d = LocalDate.parse(adv.jsonPath().getString("business_date"));

            Response bondResp = given().when().get("/api/v1/bonds/" + bondId).then().extract().response();
            lastStatus = bondResp.jsonPath().getString("status");
            System.out.println("After advance -> " + d + " (" + d.getDayOfWeek() + "): bond status = " + lastStatus);

            if (d.isAfter(maturity.plusDays(2))) {
                break;
            }
        }

        System.out.println("Final bond status: " + lastStatus);
        assertThat(lastStatus).as("Bond should reach MATURED status").isEqualTo("MATURED");

        Response maturities = given()
                .header("X-User-Id", TestConfig.INV_001)
                .when()
                .get("/api/v1/portfolio/maturities")
                .then()
                .extract().response();
        System.out.println("Maturities for INV-001: " + maturities.asPrettyString());

        final Long finalBondId = bondId;
        List<Object> principalAmounts = maturities.jsonPath()
                .getList("findAll { it.bond_id == " + finalBondId + " }.principal_amount");
        List<Object> maturityStatuses = maturities.jsonPath()
                .getList("findAll { it.bond_id == " + finalBondId + " }.status");

        System.out.println("Principal amounts for this bond: " + principalAmounts + " (expected 5000000.0)");
        System.out.println("Maturity record status: " + maturityStatuses + " (expected PAID)");

        assertThat(principalAmounts).as("A maturity/principal record should exist for this bond").isNotEmpty();
        double actualPrincipal = Double.parseDouble(principalAmounts.get(0).toString());
        assertThat(actualPrincipal)
                .as("Principal returned should equal faceValue x allocatedQuantity = 1000.00 x 5000")
                .isEqualTo(faceValue * totalSize);
        assertThat(maturityStatuses.get(0).toString()).isEqualTo("PAID");

        Response coupons = given()
                .header("X-User-Id", TestConfig.INV_001)
                .when()
                .get("/api/v1/portfolio/coupons")
                .then()
                .extract().response();

        List<String> couponDatesForBond = coupons.jsonPath()
                .getList("findAll { it.bond_id == " + finalBondId + " }.payment_date", String.class);
        System.out.println("All coupon payment dates for this bond: " + couponDatesForBond);

        long couponsAfterMaturity = couponDatesForBond.stream()
                .map(LocalDate::parse)
                .filter(d -> d.isAfter(maturity))
                .count();

        System.out.println("Coupon payments dated AFTER maturity (" + maturity + "): "
                + couponsAfterMaturity + " (should be 0)");

        assertThat(couponsAfterMaturity)
                .as("No coupon payments should exist with a payment_date after the bond's maturity date")
                .isZero();
    }
}