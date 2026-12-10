package ru.habr.hibernate.example.mapper;

import ru.habr.hibernate.example.dto.ParsedPublicationDto;
import ru.habr.hibernate.example.entity.Category;

public class CategoryMapper {

    public Category toEntity(ParsedPublicationDto.ParsedCategoryDto dto) {
        Category category = new Category();
        category.setSlug(dto.slug());
        category.setTitle(dto.title());
        return category;
    }

    public void update(Category category, ParsedPublicationDto.ParsedCategoryDto dto) {
        category.setTitle(dto.title());
    }
}
