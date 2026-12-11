package com.sky.service.impl;

import com.sky.constant.MessageConstant;
import com.sky.exception.ReportBusinessException;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.UserMapper;
import com.sky.service.WorkspaceService;
import com.sky.vo.BusinessDataVO;
import com.sky.vo.TurnoverReportVO;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The statistics refuse bad date ranges, and the operations report export fills the packaged Excel template. */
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
    void aStartDateAfterTheEndDateIsRefusedBeforeAnyQuery() {
        LocalDate begin = LocalDate.of(2026, 12, 10);
        LocalDate end = LocalDate.of(2026, 12, 1);
        // These calls used to loop forever; the timeout turns a regression into a failure instead of a hung build.
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            assertRefused(MessageConstant.REPORT_DATES_REVERSED, () -> reportService.getTurnoverStatistics(begin, end));
            assertRefused(MessageConstant.REPORT_DATES_REVERSED, () -> reportService.getUserStatistics(begin, end));
            assertRefused(MessageConstant.REPORT_DATES_REVERSED, () -> reportService.getOrderStatistics(begin, end));
            assertRefused(MessageConstant.REPORT_DATES_REVERSED, () -> reportService.getSalesTop10(begin, end));
        });
        verifyNoInteractions(orderMapper, userMapper);
    }

    @Test
    void aRangeMayCoverAtMost366Days() {
        LocalDate begin = LocalDate.of(2025, 1, 1);
        assertEquals(366, ReportServiceImpl.datesBetween(begin, begin.plusDays(365)).size());
        assertRefused(MessageConstant.REPORT_RANGE_TOO_LONG, () -> reportService.getTurnoverStatistics(begin, begin.plusDays(366)));
        assertRefused(MessageConstant.REPORT_RANGE_TOO_LONG, () -> reportService.getUserStatistics(LocalDate.of(1900, 1, 1), begin));
        verifyNoInteractions(orderMapper, userMapper);
    }

    @Test
    void missingDatesAreRefused() {
        assertRefused(MessageConstant.REPORT_DATES_REQUIRED, () -> reportService.getOrderStatistics(null, LocalDate.of(2026, 12, 1)));
        assertRefused(MessageConstant.REPORT_DATES_REQUIRED, () -> reportService.getSalesTop10(LocalDate.of(2026, 12, 1), null));
        verifyNoInteractions(orderMapper, userMapper);
    }

    @Test
    void aValidRangeHasOneEntryPerDayIncludingBothEnds() {
        LocalDate begin = LocalDate.of(2026, 12, 1);
        TurnoverReportVO week = reportService.getTurnoverStatistics(begin, LocalDate.of(2026, 12, 7));
        assertEquals("2026-12-01,2026-12-02,2026-12-03,2026-12-04,2026-12-05,2026-12-06,2026-12-07", week.getDateList());
        verify(orderMapper, times(7)).sumByMap(any());
        assertEquals("2026-12-01", reportService.getTurnoverStatistics(begin, begin).getDateList(), "a single day is a valid range");
    }

    private static void assertRefused(String message, Executable call) {
        assertEquals(message, assertThrows(ReportBusinessException.class, call).getMessage());
    }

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
