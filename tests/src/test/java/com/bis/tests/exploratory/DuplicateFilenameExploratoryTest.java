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
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("EXPLORATORY - duplicate filename re-upload")
class DuplicateFilenameExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("Re-uploading the same filename does not create a second bond and does not affect the first")
    void duplicateFilenameIsNotReprocessed() throws Exception {
        Response dateResp = given().when().get("/api/system/date").then().extract().response();
        LocalDate businessDate = LocalDate.parse(dateResp.jsonPath().getString("business_date"));
        System.out.println("Business date: " + businessDate);

        LocalDate bookOpen = businessDate.plusDays(1);
        LocalDate bookClose = businessDate.plusDays(10);
        LocalDate maturity = businessDate.plusDays(30);

        String isinA = "FILA" + (System.currentTimeMillis() % 100000000L);
        isinA = (isinA + "000000000000").substring(0, 12);
        String isinB = "FILB" + (System.currentTimeMillis() % 100000000L);
        isinB = (isinB + "000000000000").substring(0, 12);

        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        String fileName = "BONDS_" + businessDate.format(fileFmt) + "_F"
                + (int) (Math.random() * 9000 + 100) + ".csv";

        String csvA = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isinA + ",First Upload Corp,First Notes,MYR,1000.00,0.0005,"
                + maturity + ",100000," + bookOpen + "," + bookClose + "\n";

        String csvB = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isinB + ",Second Upload Corp,Second Notes,MYR,2000.00,0.0006,"
                + maturity + ",200000," + bookOpen + "," + bookClose + "\n";

        System.out.println("First upload, filename: " + fileName);
        System.out.println(csvA);
        SftpUploader.upload(fileName, csvA);

        String finalIsinA = isinA;
        boolean bondACreated = false;
        for (int i = 0; i < 10 && !bondACreated; i++) {
            Thread.sleep(1000);
            Response listResp = given().when().get("/api/v1/bonds").then().extract().response();
            if (listResp.asString().contains(finalIsinA)) {
                bondACreated = true;
            }
        }
        System.out.println("Bond A (first upload) created: " + bondACreated);
        assertThat(bondACreated).as("First upload should successfully create a bond").isTrue();

        System.out.println("Second upload (same filename, different content): " + fileName);
        System.out.println(csvB);
        SftpUploader.upload(fileName, csvB);

        Thread.sleep(5000);

        Response finalList = given().when().get("/api/v1/bonds").then().extract().response();
        System.out.println("Bonds list after duplicate-filename re-upload attempt:");
        System.out.println(finalList.asPrettyString());

        boolean bondBCreated = finalList.asString().contains(isinB);
        boolean bondAStillPresent = finalList.asString().contains(isinA);

        System.out.println("Bond B (second upload, same filename) created: " + bondBCreated + " (should be FALSE)");
        System.out.println("Bond A still present and unaffected: " + bondAStillPresent + " (should be TRUE)");

        assertThat(bondBCreated)
                .as("Second upload under a duplicate filename should NOT create a new bond")
                .isFalse();
        assertThat(bondAStillPresent)
                .as("Original bond from the first upload should remain unaffected")
                .isTrue();
    }
}