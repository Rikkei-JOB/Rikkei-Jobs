package com.rikkei.jobs.company.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.company.dto.response.ProvinceResponse;
import com.rikkei.jobs.company.service.ProvinceService;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
public class ProvinceServiceImpl implements ProvinceService {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z]+(_[A-Z]+)*$");

    private final List<ProvinceResponse> provinces;
    private final Map<String, String> namesByCode;

    public ProvinceServiceImpl(ObjectMapper objectMapper) {
        List<ProvinceResponse> loaded;
        try (InputStream in = new ClassPathResource("provinces.json").getInputStream()) {
            loaded = objectMapper.readValue(in, new TypeReference<List<ProvinceResponse>>() {});
        } catch (IOException e) {
            throw new IllegalStateException("Không đọc được danh mục tỉnh/thành provinces.json", e);
        }
        this.provinces = List.copyOf(validate(loaded));
        Map<String, String> map = new LinkedHashMap<>();
        for (ProvinceResponse p : provinces) {
            map.put(p.code(), p.name());
        }
        this.namesByCode = Map.copyOf(map);
    }

    /** Kiểm tra danh mục: không rỗng, mã/tên không trống, mã đúng định dạng và không trùng. */
    public static List<ProvinceResponse> validate(List<ProvinceResponse> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalStateException("Danh mục tỉnh/thành đang rỗng");
        }
        Set<String> seen = new HashSet<>();
        for (ProvinceResponse p : items) {
            if (p == null || p.code() == null || p.code().isBlank()) {
                throw new IllegalStateException("Mã tỉnh/thành không được để trống");
            }
            if (p.name() == null || p.name().isBlank()) {
                throw new IllegalStateException("Tên tỉnh/thành không được để trống: " + p.code());
            }
            if (!CODE_PATTERN.matcher(p.code()).matches()) {
                throw new IllegalStateException("Mã tỉnh/thành sai định dạng: " + p.code());
            }
            if (!seen.add(p.code())) {
                throw new IllegalStateException("Mã tỉnh/thành bị trùng: " + p.code());
            }
        }
        return items;
    }

    @Override
    public List<ProvinceResponse> list() {
        return provinces;
    }

    @Override
    public boolean exists(String code) {
        return code != null && namesByCode.containsKey(code);
    }

    @Override
    public Optional<String> nameOf(String code) {
        return code == null ? Optional.empty() : Optional.ofNullable(namesByCode.get(code));
    }

    @Override
    public List<ProvinceResponse> resolve(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return List.of();
        }
        Set<String> wanted = new HashSet<>(codes);
        return provinces.stream().filter(p -> wanted.contains(p.code())).toList();
    }
}
