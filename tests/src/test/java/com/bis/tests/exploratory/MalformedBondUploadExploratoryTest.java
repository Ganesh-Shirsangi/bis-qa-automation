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

@DisplayName("EXPLORATORY - malformed bond CSV upload")
class MalformedBondUploadExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("Malformed CSV (bad header + non-numeric field) must not create any bonds")
    void malformedCsvShouldNotCreateAnyBonds() throws Exception {
        String malformedCsv =
                "isin,issuerName,bondName,currency,faceValue,couponRate\n"
                + "MYBND0000BAD,MALFORMED,Missing Fields,MYR,1000.00,0.0005\n"
                + "MYBND0000XX1,Bad Corp,Bad Bond,MYR,not_a_number,0.0005,2026-07-01,100000,2026-06-01,2026-06-10\n";

        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        LocalDate today = LocalDate.now();
        String fileName = "BONDS_" + today.format(fileFmt) + "_M" + (int) (Math.random() * 9000 + 100) + ".csv";

        System.out.println("Uploading malformed file: " + fileName);
        System.out.println(malformedCsv);

        SftpUploader.upload(fileName, malformedCsv);

        Thread.sleep(3000);

        Response response = given()
                .when()
                .get("/api/v1/bonds")
                .then()
                .statusCode(200)
                .extract().response();

        System.out.println("Bonds list after malformed upload attempt:");
        System.out.println(response.asPrettyString());

        boolean badIsinPresent = response.asString().contains("MYBND0000BAD");
        boolean xx1IsinPresent = response.asString().contains("MYBND0000XX1");

        assertThat(badIsinPresent)
                .as("ISIN from malformed row 1 (valid-looking but header was wrong) should NOT be created")
                .isFalse();
        assertThat(xx1IsinPresent)
                .as("ISIN from malformed row 2 (non-numeric faceValue) should NOT be created")
                .isFalse();
    }
}