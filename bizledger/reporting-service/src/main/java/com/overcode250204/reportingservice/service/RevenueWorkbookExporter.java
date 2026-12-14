package com.overcode250204.reportingservice.service;

import com.overcode250204.reportingservice.dto.RevenueTrendPoint;
import lombok.RequiredArgsConstructor;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.poifs.crypt.EncryptionInfo;
import org.apache.poi.poifs.crypt.EncryptionMode;
import org.apache.poi.poifs.crypt.Encryptor;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import com.overcode250204.reportingservice.exception.InvalidExportPasswordException;

@Component
@RequiredArgsConstructor
public class RevenueWorkbookExporter {
    private final ReportingQueryService queryService;

    public byte[] export(UUID tenantId, LocalDate from, LocalDate to, String password) {
        if (password == null || password.length() < 12 || password.length() > 128) {
            throw new InvalidExportPasswordException();
        }
        List<RevenueTrendPoint> points = queryService.revenueRows(tenantId, from, to);
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Revenue");
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFont(headerFont);

            Row header = sheet.createRow(0);
            String[] columns = {"Date (UTC)", "Currency", "Net revenue", "Paid orders"};
            for (int index = 0; index < columns.length; index++) {
                var cell = header.createCell(index);
                cell.setCellValue(columns[index]);
                cell.setCellStyle(headerStyle);
            }
            int rowIndex = 1;
            for (RevenueTrendPoint point : points) {
                Row row = sheet.createRow(rowIndex++);
                row.createCell(0).setCellValue(point.date().toString());
                row.createCell(1).setCellValue(point.currency());
                row.createCell(2).setCellValue(point.revenue().doubleValue());
                row.createCell(3).setCellValue(point.orders());
            }
            for (int column = 0; column < columns.length; column++) sheet.setColumnWidth(column, column == 0 ? 18 * 256 : 20 * 256);
            sheet.createFreezePane(0, 1);
            workbook.write(output);
            return encrypt(output.toByteArray(), password);
        } catch (IOException | GeneralSecurityException | InvalidFormatException exception) {
            throw new IllegalStateException("Could not generate revenue workbook", exception);
        }
    }

    private static byte[] encrypt(byte[] workbookBytes, String password)
            throws IOException, GeneralSecurityException, InvalidFormatException {
        try (POIFSFileSystem fileSystem = new POIFSFileSystem();
             OPCPackage packageFile = OPCPackage.open(new ByteArrayInputStream(workbookBytes));
             ByteArrayOutputStream encryptedOutput = new ByteArrayOutputStream()) {
            EncryptionInfo encryptionInfo = new EncryptionInfo(EncryptionMode.agile);
            Encryptor encryptor = encryptionInfo.getEncryptor();
            encryptor.confirmPassword(password);
            try (OutputStream encryptedPackage = encryptor.getDataStream(fileSystem)) {
                packageFile.save(encryptedPackage);
            }
            fileSystem.writeFilesystem(encryptedOutput);
            return encryptedOutput.toByteArray();
        }
    }
}
