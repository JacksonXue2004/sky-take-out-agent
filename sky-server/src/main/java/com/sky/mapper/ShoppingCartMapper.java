package com.sky.mapper;

import com.sky.entity.ShoppingCart;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;

@Mapper
public interface ShoppingCartMapper {

    List<ShoppingCart> list(ShoppingCart shoppingCart);

    /**
     * The rows of exactly one cart line. Unlike list(), a null dishFlavor matches only rows without
     * options, so "Kung Pao Chicken" and "Kung Pao Chicken, Mild" stay separate lines.
     * {@code <=>} is MySQL's NULL-safe equality: NULL <=> NULL is true.
     */
    @Select("select * from shopping_cart where user_id = #{userId} and dish_id <=> #{dishId} " +
            "and setmeal_id <=> #{setmealId} and dish_flavor <=> #{dishFlavor} order by id")
    List<ShoppingCart> listLine(ShoppingCart line);

    @Update("update shopping_cart set number = #{number} where id = #{id}")
    void updateNumberById(ShoppingCart shoppingCart);

    @Insert("insert into shopping_cart (name, user_id, dish_id, setmeal_id, dish_flavor, number, amount, image, create_time) " +
            " values (#{name},#{userId},#{dishId},#{setmealId},#{dishFlavor},#{number},#{amount},#{image},#{createTime})")
    void insert(ShoppingCart shoppingCart);

    @Delete("delete from shopping_cart where user_id = #{userId}")
    void deleteByUserId(Long userId);

    @Delete("delete from shopping_cart where id = #{id}")
    void deleteById(Long id);

    void insertBatch(List<ShoppingCart> shoppingCartList);
}
