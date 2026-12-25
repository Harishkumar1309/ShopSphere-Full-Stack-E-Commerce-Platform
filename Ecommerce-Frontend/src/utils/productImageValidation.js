export const ALLOWED_IMAGE_TYPES = [
  "image/jpeg",
  "image/jpg",
  "image/png",
  "image/gif",
  "image/webp",
];

export const MAX_IMAGE_BYTES = 5 * 1024 * 1024;
export const IMAGE_ACCEPT_ATTR = "image/jpeg,image/png,image/gif,image/webp";

export const validateProductImage = (file) => {
  if (!file) {
    return "Choose a product image before submitting.";
  }
  if (!ALLOWED_IMAGE_TYPES.includes(String(file.type).toLowerCase())) {
    return "Only JPEG, PNG, GIF, or WEBP images are supported.";
  }
  if (file.size > MAX_IMAGE_BYTES) {
    return "Choose an image smaller than 5 MB.";
  }
  return "";
};
