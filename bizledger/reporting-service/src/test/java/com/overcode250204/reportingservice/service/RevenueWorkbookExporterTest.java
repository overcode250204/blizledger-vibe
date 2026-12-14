package com.overcode250204.reportingservice.service;

import com.overcode250204.reportingservice.dto.RevenueTrendPoint;
import com.overcode250204.reportingservice.exception.InvalidExportPasswordException;
import org.apache.poi.poifs.crypt.Decryptor;
import org.apache.poi.poifs.crypt.EncryptionInfo;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RevenueWorkbookExporterTest {
    @Test
    void rejectsWeakExportPasswordsBeforeReadingReportData() {
        RevenueWorkbookExporter exporter = new RevenueWorkbookExporter(mock(ReportingQueryService.class));
        assertThrows(InvalidExportPasswordException.class,
                () -> exporter.export(UUID.randomUUID(), LocalDate.now(), LocalDate.now(), "short"));
    }

    @Test
    void createsReadableXlsxWithCurrencyAndNetRevenueColumns() throws Exception {
        ReportingQueryService queryService = mock(ReportingQueryService.class);
        when(queryService.revenueRows(UUID.fromString("00000000-0000-0000-0000-000000000001"),
                LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-02")))
                .thenReturn(List.of(new RevenueTrendPoint(LocalDate.parse("2026-01-02"), "VND", new BigDecimal("9000"), 1)));
        RevenueWorkbookExporter exporter = new RevenueWorkbookExporter(queryService);

        byte[] bytes = exporter.export(UUID.fromString("00000000-0000-0000-0000-000000000001"),
                LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-02"), "strong-test-password");

        try (POIFSFileSystem fileSystem = new POIFSFileSystem(new ByteArrayInputStream(bytes))) {
            Decryptor decryptor = Decryptor.getInstance(new EncryptionInfo(fileSystem));
            org.junit.jupiter.api.Assertions.assertTrue(decryptor.verifyPassword("strong-test-password"));
            try (XSSFWorkbook workbook = new XSSFWorkbook(decryptor.getDataStream(fileSystem))) {
            var sheet = workbook.getSheet("Revenue");
            assertEquals("Currency", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("VND", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals(9000.0, sheet.getRow(1).getCell(2).getNumericCellValue());
            }
        }
    }
}
