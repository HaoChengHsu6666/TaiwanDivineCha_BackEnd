package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.dto.ContactUsRequest;
import com.chrishsu.taiwanDivineCha.model.ContactUs;
import com.chrishsu.taiwanDivineCha.repository.ContactUsRepository;
import com.chrishsu.taiwanDivineCha.service.ContactUsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.Date;

@Service
@RequiredArgsConstructor
public class ContactUsServiceImpl implements ContactUsService {

    private final ContactUsRepository contactUsRepository;

    @Override
    public void createContactUs(ContactUsRequest request) {
        // 一律建立新資料：id 由資料庫產生，用戶端無法指定
        ContactUs contactUs = new ContactUs();
        contactUs.setInquiryItem(request.getInquiryItem().trim());
        // 選填：空白存成 null
        contactUs.setCompanyName(StringUtils.hasText(request.getCompanyName()) ? request.getCompanyName().trim() : null);
        contactUs.setContactPerson(request.getContactPerson().trim());
        contactUs.setContactPhone(request.getContactPhone().trim());
        contactUs.setEmail(request.getEmail().trim());
        contactUs.setEstimatedQuantity(request.getEstimatedQuantity());
        contactUs.setBudgetPerUnit(request.getBudgetPerUnit());
        contactUs.setDeliveryDate(request.getDeliveryDate() == null ? null : Date.valueOf(request.getDeliveryDate()));
        contactUs.setRemarks(request.getRemarks());
        contactUsRepository.save(contactUs);
    }
}
