package com.sky.constant;

public class MessageConstant {

    public static final String PASSWORD_ERROR = "Incorrect password";
    public static final String ACCOUNT_NOT_FOUND = "Account not found";
    public static final String ACCOUNT_LOCKED = "Account is locked";
    public static final String ALREADY_EXISTS = "Already exists";
    public static final String UNKNOWN_ERROR = "Unknown error";
    public static final String USER_NOT_LOGIN = "Authentication required";
    public static final String CATEGORY_BE_RELATED_BY_SETMEAL = "This category is used by a combo and cannot be deleted";
    public static final String CATEGORY_BE_RELATED_BY_DISH = "This category is used by a menu item and cannot be deleted";
    public static final String SHOPPING_CART_IS_NULL = "The shopping cart is empty";
    public static final String ADDRESS_BOOK_IS_NULL = "Select a delivery address before placing an order";
    public static final String ADDRESS_BOOK_NOT_FOUND = "Address not found";
    public static final String REPORT_DATES_REQUIRED = "Choose a start date and an end date";
    public static final String REPORT_DATES_REVERSED = "The start date must not be after the end date";
    public static final String REPORT_RANGE_TOO_LONG = "Choose a range of at most 366 days";
    public static final String LOGIN_FAILED = "Login failed";
    public static final String UPLOAD_FAILED = "File upload failed";
    public static final String SETMEAL_ENABLE_FAILED = "This combo contains unavailable items and cannot be enabled";
    public static final String PASSWORD_EDIT_FAILED = "Password update failed";
    public static final String NEW_PASSWORD_INVALID = "The new password must be 6 to 20 letters or digits";
    public static final String DISH_ON_SALE = "An item that is currently on sale cannot be deleted";
    public static final String SETMEAL_ON_SALE = "A combo that is currently on sale cannot be deleted";
    public static final String DISH_BE_RELATED_BY_SETMEAL = "This item is used by a combo and cannot be deleted";
    public static final String ORDER_STATUS_ERROR = "Invalid order status";
    public static final String ORDER_STATUS_CHANGED = "The order was updated by another request. Refresh and try again";
    public static final String ORDER_NOT_FOUND = "Order not found";
    public static final String PAYMENT_PROVIDER_UNAVAILABLE = "The payment provider is unavailable. Please try again later";
    public static final String IDEMPOTENCY_KEY_INVALID = "Idempotency-Key must be 8 to 64 letters, digits, '-' or '_'";
    public static final String SHOP_CLOSED = "The shop is closed and is not taking orders right now";
    public static final String SHOP_STATUS_INVALID = "The shop status must be 1 (open) or 0 (closed)";
    public static final String CART_QUANTITY_INVALID = "The quantity must be a whole number from 0 to 20";
    public static final String CART_ITEM_INVALID = "Give exactly one of dishId and setmealId";
    public static final String CART_ITEM_UNAVAILABLE = "This item is not available right now";
    public static final String CART_OPTION_INVALID = "This dish has no option named ";
    public static final String CART_OPTION_CONFLICT = "Choose only one option from ";
    public static final String ASSISTANT_MESSAGE_INVALID = "Write a message of 1 to 500 characters";
    public static final String ASSISTANT_CONVERSATION_INVALID = "conversationId must be 8 to 64 letters, digits or '-'";

}
