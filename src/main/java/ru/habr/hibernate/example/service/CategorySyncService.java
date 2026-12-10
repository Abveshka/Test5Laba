package ru.habr.hibernate.example.service;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Category;
import ru.habr.hibernate.example.mapper.CategoryMapper;
import ru.habr.hibernate.example.repository.CategoryRepository;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CategorySyncService {
    private final CategoryRepository categoryRepository;
    private final CategoryMapper mapper;

    public CategorySyncService(CategoryRepository categoryRepository, CategoryMapper mapper) {
        this.categoryRepository = categoryRepository;
        this.mapper = mapper;
    }

    public Set<Category> findOrCreateAll(List<ParsedPublicationDto.ParsedCategoryDto> dtos) {
        Set<Category> result = new HashSet<>();
        for (ParsedPublicationDto.ParsedCategoryDto dto : dtos) {
            result.add(findOrCreate(dto));
        }
        return result;
    }

    private Category findOrCreate(ParsedPublicationDto.ParsedCategoryDto dto) {
        return categoryRepository.findBySlug(dto.slug())
                .map(existing -> {
                    mapper.update(existing, dto);
                    return existing;
                })
                .orElseGet(() -> categoryRepository.save(mapper.toEntity(dto)));
    }
}
