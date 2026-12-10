package com.sky.service.impl;

import com.sky.mapper.OrderMapper;
import com.sky.mapper.UserMapper;
import com.sky.service.WorkspaceService;
import com.sky.vo.BusinessDataVO;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The operations report export fills the Excel template packaged with the application. */
@ExtendWith(MockitoExtension.class)
class ReportServiceImplTest {

    @Mock
    private OrderMapper orderMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private WorkspaceService workspaceService;

    @InjectMocks
    private ReportServiceImpl reportService;

    @Test
    void theExportFillsTheTemplateWithTheLast30Days() throws Exception {
        LocalDate first = LocalDate.now().minusDays(30);
        LocalDate last = LocalDate.now().minusDays(1);
        when(workspaceService.getBusinessData(any(LocalDateTime.class), any(LocalDateTime.class))).thenAnswer(call -> {
            LocalDate begin = call.<LocalDateTime>getArgument(0).toLocalDate();
            LocalDate end = call.<LocalDateTime>getArgument(1).toLocalDate();
            if (!begin.equals(end)) {
                return BusinessDataVO.builder()
                        .turnover(1234.5).validOrderCount(40).orderCompletionRate(0.8).unitPrice(30.86).newUsers(12)
                        .build();
            }
            // One day: the revenue is 10 times the day's number, so each row can be told apart.
            int day = (int) (begin.toEpochDay() - first.toEpochDay()) + 1;
            return BusinessDataVO.builder()
                    .turnover(day * 10.0).validOrderCount(day).orderCompletionRate(1.0).unitPrice(10.0).newUsers(0)
                    .build();
        });

        MockHttpServletResponse response = new MockHttpServletResponse();
        reportService.exportBusinessData(response);

        assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", response.getContentType());
        assertTrue(response.getHeader("Content-Disposition").contains("Operations-Report.xlsx"));
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            XSSFSheet sheet = excel.getSheet("Sheet1");
            assertEquals("Operations Report", text(sheet, 0, 1));
            assertEquals("Period: " + first + " to " + last, text(sheet, 1, 1));

            assertEquals("Revenue", text(sheet, 3, 1));
            assertEquals(1234.5, number(sheet, 3, 2));
            assertEquals(0.8, number(sheet, 3, 4));
            assertEquals(12.0, number(sheet, 3, 6));
            assertEquals(40.0, number(sheet, 4, 2));
            assertEquals(30.86, number(sheet, 4, 4));

            assertEquals("Date", text(sheet, 6, 1));
            assertEquals("Average Order Value", text(sheet, 6, 5));
            assertEquals(first.toString(), text(sheet, 7, 1));
            assertEquals(10.0, number(sheet, 7, 2));
            assertEquals(last.toString(), text(sheet, 36, 1));
            assertEquals(300.0, number(sheet, 36, 2));
        }
        // Once for the whole period, then once for each of the 30 days.
        verify(workspaceService, times(31)).getBusinessData(any(LocalDateTime.class), any(LocalDateTime.class));
    }

    private static String text(XSSFSheet sheet, int row, int cell) {
        return sheet.getRow(row).getCell(cell).getStringCellValue();
    }

    private static double number(XSSFSheet sheet, int row, int cell) {
        return sheet.getRow(row).getCell(cell).getNumericCellValue();
    }
}
