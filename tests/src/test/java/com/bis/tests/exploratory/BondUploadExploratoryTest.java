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

@DisplayName("EXPLORATORY - bond upload via SFTP")
class BondUploadExploratoryTest {

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = TestConfig.API_BASE_URL;
    }

    @Test
    @DisplayName("Upload a valid bond CSV and confirm it appears in v1 bonds list")
    void uploadValidBondAndVerifyItAppears() throws Exception {
        DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd");
        LocalDate today = LocalDate.now();

        String isin = "EXPL" + System.currentTimeMillis() % 100000000L;
        isin = (isin + "000000000000").substring(0, 12);

        LocalDate bookOpen = today.plusDays(1);
        LocalDate bookClose = today.plusDays(5);
        LocalDate maturity = today.plusDays(20);

        String csv = "isin,issuerName,bondName,currency,faceValue,couponRate,maturityDate,totalSize,bookOpenDate,bookCloseDate\n"
                + isin + ",Exploratory Corp,Explore Test Notes,MYR,1000.00,0.0005,"
                + maturity + "," + 100000 + "," + bookOpen + "," + bookClose + "\n";

        String fileName = "BONDS_" + today.format(fileFmt) + "_" + (900 + (int) (Math.random() * 99)) + ".csv";

        System.out.println("Uploading file: " + fileName);
        System.out.println(csv);

        SftpUploader.upload(fileName, csv);

        String finalIsin = isin;
        boolean found = false;
        Response lastResponse = null;
        for (int attempt = 0; attempt < 10; attempt++) {
            Thread.sleep(1000);
            lastResponse = given()
                    .when()
                    .get("/api/v1/bonds")
                    .then()
                    .extract().response();

            System.out.println("Attempt " + attempt + " - status: " + lastResponse.statusCode());
            System.out.println(lastResponse.asPrettyString());

            if (lastResponse.statusCode() == 200
                    && lastResponse.asString().contains(finalIsin)) {
                found = true;
                break;
            }
        }

        assertThat(found)
                .as("Bond with ISIN %s should appear in /api/v1/bonds within polling window. Last response: %s",
                        finalIsin, lastResponse != null ? lastResponse.asPrettyString() : "null")
                .isTrue();
    }
}