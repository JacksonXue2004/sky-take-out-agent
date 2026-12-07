package com.sky.service.impl;

import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.ShoppingCartItemDTO;
import com.sky.entity.Dish;
import com.sky.entity.DishFlavor;
import com.sky.entity.Setmeal;
import com.sky.entity.ShoppingCart;
import com.sky.exception.ShoppingCartBusinessException;
import com.sky.mapper.DishFlavorMapper;
import com.sky.mapper.DishMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.mapper.ShoppingCartMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShoppingCartServiceImplTest {

    private static final Long USER_ID = 7L;
    private static final Long DISH_ID = 101L;

    @Mock
    private ShoppingCartMapper shoppingCartMapper;
    @Mock
    private DishMapper dishMapper;
    @Mock
    private SetmealMapper setmealMapper;
    @Mock
    private DishFlavorMapper dishFlavorMapper;

    @InjectMocks
    private ShoppingCartServiceImpl shoppingCartService;

    private final List<ShoppingCart> cartAfterwards = Collections.singletonList(new ShoppingCart());

    @BeforeEach
    void setUp() {
        BaseContext.setCurrentId(USER_ID);
        lenient().when(shoppingCartMapper.list(any())).thenReturn(cartAfterwards);
        lenient().when(dishFlavorMapper.getByDishId(DISH_ID)).thenReturn(Arrays.asList(
                // Listed out of id order on purpose: options are written in the order of the group ids.
                flavor(102L, "Dietary Preferences", "[\"No Scallions\",\"No Garlic\",\"No Cilantro\",\"No Chili\"]"),
                flavor(101L, "Spice Level", "[\"Not Spicy\",\"Mild\",\"Medium\",\"Extra Spicy\"]")));
    }

    @AfterEach
    void signOut() {
        BaseContext.removeCurrentId();
    }

    @Test
    void addsANewLineWithTheMenuPriceAndTheOptionsWrittenAsTheMenuDoes() {
        when(dishMapper.getById(DISH_ID)).thenReturn(dish(1));
        when(shoppingCartMapper.listLine(any())).thenReturn(Collections.emptyList());

        List<ShoppingCart> cart = shoppingCartService.setItemQuantity(dishRequest(" no garlic , MILD ", 2));

        ArgumentCaptor<ShoppingCart> inserted = ArgumentCaptor.forClass(ShoppingCart.class);
        verify(shoppingCartMapper).insert(inserted.capture());
        assertEquals(USER_ID, inserted.getValue().getUserId());
        assertEquals(DISH_ID, inserted.getValue().getDishId());
        assertEquals("Mild,No Garlic", inserted.getValue().getDishFlavor());
        assertEquals(2, inserted.getValue().getNumber());
        assertEquals(new BigDecimal("14.99"), inserted.getValue().getAmount());
        assertEquals("Kung Pao Chicken", inserted.getValue().getName());
        assertSame(cartAfterwards, cart);
    }

    @Test
    void repeatingTheSameRequestLeavesTheCartAsItIs() {
        when(dishMapper.getById(DISH_ID)).thenReturn(dish(1));
        when(shoppingCartMapper.listLine(any())).thenReturn(Collections.singletonList(row(5L, 2)));

        shoppingCartService.setItemQuantity(dishRequest("Mild", 2));

        verify(shoppingCartMapper, never()).insert(any());
        verify(shoppingCartMapper, never()).updateNumberById(any());
        verify(shoppingCartMapper, never()).deleteById(any());
    }

    @Test
    void setsTheQuantityInsteadOfAddingToIt() {
        when(dishMapper.getById(DISH_ID)).thenReturn(dish(1));
        when(shoppingCartMapper.listLine(any())).thenReturn(Collections.singletonList(row(5L, 2)));

        shoppingCartService.setItemQuantity(dishRequest("Mild", 3));

        ArgumentCaptor<ShoppingCart> updated = ArgumentCaptor.forClass(ShoppingCart.class);
        verify(shoppingCartMapper).updateNumberById(updated.capture());
        assertEquals(5L, updated.getValue().getId());
        assertEquals(3, updated.getValue().getNumber());
    }

    @Test
    void zeroRemovesTheLineEvenWhenTheDishIsNoLongerOnSale() {
        when(dishMapper.getById(DISH_ID)).thenReturn(dish(0));
        when(shoppingCartMapper.listLine(any())).thenReturn(Collections.singletonList(row(5L, 2)));

        shoppingCartService.setItemQuantity(dishRequest("Mild", 0));

        verify(shoppingCartMapper).deleteById(5L);
        verify(shoppingCartMapper, never()).insert(any());
    }

    @Test
    void foldsRowsLeftByRacingRequestsIntoOne() {
        when(dishMapper.getById(DISH_ID)).thenReturn(dish(1));
        when(shoppingCartMapper.listLine(any())).thenReturn(Arrays.asList(row(5L, 2), row(6L, 2)));

        shoppingCartService.setItemQuantity(dishRequest("Mild", 2));

        verify(shoppingCartMapper).deleteById(6L);
        verify(shoppingCartMapper, never()).deleteById(5L);
        verify(shoppingCartMapper, never()).updateNumberById(any());
    }

    @Test
    void noOptionsLooksUpTheLineWithoutOptions() {
        when(dishMapper.getById(DISH_ID)).thenReturn(dish(1));
        when(shoppingCartMapper.listLine(any())).thenReturn(Collections.emptyList());

        shoppingCartService.setItemQuantity(dishRequest("  ", 1));

        ArgumentCaptor<ShoppingCart> line = ArgumentCaptor.forClass(ShoppingCart.class);
        verify(shoppingCartMapper).listLine(line.capture());
        assertNull(line.getValue().getDishFlavor());
    }

    @Test
    void addsACombo() {
        Setmeal combo = Setmeal.builder().id(3L).name("Kung Pao Lunch Set").price(new BigDecimal("19.99")).status(1).build();
        when(setmealMapper.getById(3L)).thenReturn(combo);
        when(shoppingCartMapper.listLine(any())).thenReturn(Collections.emptyList());
        ShoppingCartItemDTO request = new ShoppingCartItemDTO();
        request.setSetmealId(3L);
        request.setNumber(1);

        shoppingCartService.setItemQuantity(request);

        ArgumentCaptor<ShoppingCart> inserted = ArgumentCaptor.forClass(ShoppingCart.class);
        verify(shoppingCartMapper).insert(inserted.capture());
        assertEquals(3L, inserted.getValue().getSetmealId());
        assertNull(inserted.getValue().getDishId());
        assertEquals(new BigDecimal("19.99"), inserted.getValue().getAmount());
    }

    @Test
    void rejectsQuantitiesOutsideZeroToTwenty() {
        for (Integer number : Arrays.asList(-1, 21, null)) {
            ShoppingCartBusinessException e = assertThrows(ShoppingCartBusinessException.class,
                    () -> shoppingCartService.setItemQuantity(dishRequest(null, number)));
            assertEquals(MessageConstant.CART_QUANTITY_INVALID, e.getMessage());
        }
        verify(shoppingCartMapper, never()).listLine(any());
    }

    @Test
    void needsExactlyOneOfDishAndCombo() {
        ShoppingCartItemDTO both = dishRequest(null, 1);
        both.setSetmealId(3L);
        ShoppingCartItemDTO neither = new ShoppingCartItemDTO();
        neither.setNumber(1);

        for (ShoppingCartItemDTO request : Arrays.asList(both, neither)) {
            ShoppingCartBusinessException e = assertThrows(ShoppingCartBusinessException.class,
                    () -> shoppingCartService.setItemQuantity(request));
            assertEquals(MessageConstant.CART_ITEM_INVALID, e.getMessage());
        }
    }

    @Test
    void refusesToAddADishThatIsNotOnSaleOrDoesNotExist() {
        when(dishMapper.getById(DISH_ID)).thenReturn(dish(0), (Dish) null);

        for (int attempt = 0; attempt < 2; attempt++) {
            ShoppingCartBusinessException e = assertThrows(ShoppingCartBusinessException.class,
                    () -> shoppingCartService.setItemQuantity(dishRequest(null, 1)));
            assertEquals(MessageConstant.CART_ITEM_UNAVAILABLE, e.getMessage());
        }
        verify(shoppingCartMapper, never()).insert(any());
    }

    @Test
    void rejectsOptionsTheDishDoesNotOffer() {
        when(dishMapper.getById(DISH_ID)).thenReturn(dish(1));

        ShoppingCartBusinessException e = assertThrows(ShoppingCartBusinessException.class,
                () -> shoppingCartService.setItemQuantity(dishRequest("Mild,Volcano Hot", 1)));

        assertEquals(MessageConstant.CART_OPTION_INVALID + "Volcano Hot", e.getMessage());
        verify(shoppingCartMapper, never()).insert(any());
    }

    @Test
    void rejectsTwoOptionsFromOneGroup() {
        when(dishMapper.getById(DISH_ID)).thenReturn(dish(1));

        ShoppingCartBusinessException e = assertThrows(ShoppingCartBusinessException.class,
                () -> shoppingCartService.setItemQuantity(dishRequest("Mild,Medium", 1)));

        assertEquals(MessageConstant.CART_OPTION_CONFLICT + "Spice Level", e.getMessage());
    }

    private static ShoppingCartItemDTO dishRequest(String options, Integer number) {
        ShoppingCartItemDTO request = new ShoppingCartItemDTO();
        request.setDishId(DISH_ID);
        request.setDishFlavor(options);
        request.setNumber(number);
        return request;
    }

    private static Dish dish(int status) {
        return Dish.builder().id(DISH_ID).name("Kung Pao Chicken").price(new BigDecimal("14.99"))
                .image("/images/dishes/kung-pao-chicken.jpg").status(status).build();
    }

    private static DishFlavor flavor(Long id, String name, String options) {
        return DishFlavor.builder().id(id).dishId(DISH_ID).name(name).value(options).build();
    }

    private static ShoppingCart row(Long id, int number) {
        return ShoppingCart.builder().id(id).userId(USER_ID).dishId(DISH_ID).dishFlavor("Mild").number(number).build();
    }
}
