package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.dto.response.CloudinarySignResponse;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.service.CloudinarySignatureService;
import com.rikkei.jobs.company.service.CompanyService;
import com.rikkei.jobs.company.util.CloudinarySigner;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CloudinarySignatureServiceImpl implements CloudinarySignatureService {

    private static final String ALLOWED_FORMATS = "jpg,png";

    private final CompanyService companyService;
    private final AppProperties appProperties;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public CloudinarySignResponse signUpload(UUID hrUserId) {
        Company company = companyService.findMine(hrUserId);
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new CompanyException(CompanyErrorCode.COMPANY_LOCKED);
        }

        AppProperties.Cloudinary cloudinary = appProperties.getCloudinary();
        if (!cloudinary.isConfigured()) {
            throw new CompanyException(CompanyErrorCode.IMAGE_UPLOAD_NOT_CONFIGURED);
        }

        long timestamp = clock.instant().getEpochSecond();
        String folder = cloudinary.getUploadFolder();
        String signature = CloudinarySigner.sign(
                Map.of(
                        "allowed_formats", ALLOWED_FORMATS,
                        "folder", folder,
                        "timestamp", String.valueOf(timestamp)),
                cloudinary.getApiSecret());

        return new CloudinarySignResponse(
                cloudinary.getCloudName(),
                cloudinary.getApiKey(),
                timestamp,
                signature,
                folder,
                ALLOWED_FORMATS);
    }
}
