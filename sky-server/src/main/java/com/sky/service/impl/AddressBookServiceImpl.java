package com.sky.service.impl;

import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.entity.AddressBook;
import com.sky.exception.AddressBookBusinessException;
import com.sky.mapper.AddressBookMapper;
import com.sky.service.AddressBookService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@Slf4j
public class AddressBookServiceImpl implements AddressBookService {
    @Autowired
    private AddressBookMapper addressBookMapper;

    public List<AddressBook> list(AddressBook addressBook) {
        return addressBookMapper.list(addressBook);
    }

    public void save(AddressBook addressBook) {
        addressBook.setUserId(BaseContext.getCurrentId());
        addressBook.setIsDefault(0);
        addressBookMapper.insert(addressBook);
    }

    public AddressBook getById(Long id) {
        return ownAddress(id);
    }

    public void update(AddressBook addressBook) {
        ownAddress(addressBook.getId());
        // The UPDATE also matches on the owner, whatever user id the request body carries.
        addressBook.setUserId(BaseContext.getCurrentId());
        addressBookMapper.update(addressBook);
    }

    @Transactional
    public void setDefault(AddressBook addressBook) {
        AddressBook address = ownAddress(addressBook.getId());
        Long userId = address.getUserId();

        addressBookMapper.updateIsDefaultByUserId(AddressBook.builder().userId(userId).isDefault(0).build());
        addressBookMapper.update(AddressBook.builder().id(address.getId()).userId(userId).isDefault(1).build());
    }

    public void deleteById(Long id) {
        if (addressBookMapper.deleteByIdAndUserId(id, BaseContext.getCurrentId()) == 0) {
            throw new AddressBookBusinessException(MessageConstant.ADDRESS_BOOK_NOT_FOUND);
        }
    }

    /**
     * One of the signed-in customer's addresses. Another customer's address is reported as not found,
     * the same as a missing one, so ids cannot be probed.
     */
    private AddressBook ownAddress(Long id) {
        AddressBook address = addressBookMapper.getByIdAndUserId(id, BaseContext.getCurrentId());
        if (address == null) {
            throw new AddressBookBusinessException(MessageConstant.ADDRESS_BOOK_NOT_FOUND);
        }
        return address;
    }

}
