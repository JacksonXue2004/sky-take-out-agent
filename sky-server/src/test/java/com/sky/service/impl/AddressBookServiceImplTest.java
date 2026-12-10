package com.sky.service.impl;

import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.entity.AddressBook;
import com.sky.exception.AddressBookBusinessException;
import com.sky.mapper.AddressBookMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A customer can read, change and delete only their own addresses. */
@ExtendWith(MockitoExtension.class)
class AddressBookServiceImplTest {

    private static final long CUSTOMER = 7L;
    private static final long SOMEONE_ELSE = 8L;

    @Mock
    private AddressBookMapper addressBookMapper;

    @InjectMocks
    private AddressBookServiceImpl addressBookService;

    @BeforeEach
    void signIn() {
        BaseContext.setCurrentId(CUSTOMER);
    }

    @AfterEach
    void signOut() {
        BaseContext.removeCurrentId();
    }

    @Test
    void aCustomerReadsTheirOwnAddress() {
        AddressBook own = own(5L);
        when(addressBookMapper.getByIdAndUserId(5L, CUSTOMER)).thenReturn(own);

        assertSame(own, addressBookService.getById(5L));
    }

    @Test
    void anotherCustomersAddressIsReportedAsNotFound() {
        when(addressBookMapper.getByIdAndUserId(6L, CUSTOMER)).thenReturn(null);

        AddressBookBusinessException e = assertThrows(AddressBookBusinessException.class, () -> addressBookService.getById(6L));

        assertEquals(MessageConstant.ADDRESS_BOOK_NOT_FOUND, e.getMessage());
        verify(addressBookMapper, never()).getById(anyLong());
    }

    @Test
    void anUpdateIsForTheSignedInCustomerWhateverTheBodySays() {
        when(addressBookMapper.getByIdAndUserId(5L, CUSTOMER)).thenReturn(own(5L));

        addressBookService.update(AddressBook.builder().id(5L).userId(SOMEONE_ELSE).detail("2 Main St").build());

        ArgumentCaptor<AddressBook> saved = ArgumentCaptor.forClass(AddressBook.class);
        verify(addressBookMapper).update(saved.capture());
        assertEquals(CUSTOMER, saved.getValue().getUserId());
        assertEquals("2 Main St", saved.getValue().getDetail());
    }

    @Test
    void anUpdateOfAnotherCustomersAddressChangesNothing() {
        when(addressBookMapper.getByIdAndUserId(6L, CUSTOMER)).thenReturn(null);

        assertThrows(AddressBookBusinessException.class,
                () -> addressBookService.update(AddressBook.builder().id(6L).detail("2 Main St").build()));

        verify(addressBookMapper, never()).update(any());
    }

    @Test
    void settingTheDefaultClearsTheCustomersOldDefaultFirst() {
        when(addressBookMapper.getByIdAndUserId(5L, CUSTOMER)).thenReturn(own(5L));

        addressBookService.setDefault(AddressBook.builder().id(5L).userId(SOMEONE_ELSE).build());

        InOrder order = inOrder(addressBookMapper);
        order.verify(addressBookMapper).updateIsDefaultByUserId(
                argThat(a -> Long.valueOf(CUSTOMER).equals(a.getUserId()) && Integer.valueOf(0).equals(a.getIsDefault())));
        order.verify(addressBookMapper).update(argThat(a -> Long.valueOf(5L).equals(a.getId())
                && Long.valueOf(CUSTOMER).equals(a.getUserId()) && Integer.valueOf(1).equals(a.getIsDefault())));
    }

    @Test
    void anotherCustomersAddressCannotBecomeTheDefault() {
        when(addressBookMapper.getByIdAndUserId(6L, CUSTOMER)).thenReturn(null);

        assertThrows(AddressBookBusinessException.class,
                () -> addressBookService.setDefault(AddressBook.builder().id(6L).build()));

        verify(addressBookMapper, never()).updateIsDefaultByUserId(any());
        verify(addressBookMapper, never()).update(any());
    }

    @Test
    void aCustomerDeletesTheirOwnAddress() {
        when(addressBookMapper.deleteByIdAndUserId(5L, CUSTOMER)).thenReturn(1);

        addressBookService.deleteById(5L);

        verify(addressBookMapper).deleteByIdAndUserId(5L, CUSTOMER);
    }

    @Test
    void deletingAnotherCustomersAddressIsReportedAsNotFound() {
        when(addressBookMapper.deleteByIdAndUserId(6L, CUSTOMER)).thenReturn(0);

        AddressBookBusinessException e = assertThrows(AddressBookBusinessException.class, () -> addressBookService.deleteById(6L));

        assertEquals(MessageConstant.ADDRESS_BOOK_NOT_FOUND, e.getMessage());
    }

    private static AddressBook own(long id) {
        return AddressBook.builder().id(id).userId(CUSTOMER).detail("1 Main St").isDefault(0).build();
    }
}
