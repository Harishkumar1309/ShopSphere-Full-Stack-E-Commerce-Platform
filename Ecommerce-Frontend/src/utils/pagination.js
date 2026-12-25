export const unwrapPage = (data) => {
  if (data && Array.isArray(data.content)) {
    return {
      content: data.content,
      page: Number(data.page) || 0,
      size: Number(data.size) || data.content.length,
      totalElements: Number(data.totalElements) || data.content.length,
      totalPages: Number(data.totalPages) || (data.content.length ? 1 : 0),
      first: Boolean(data.first),
      last: Boolean(data.last),
    };
  }
  const list = Array.isArray(data) ? data : [];
  return {
    content: list,
    page: 0,
    size: list.length,
    totalElements: list.length,
    totalPages: list.length ? 1 : 0,
    first: true,
    last: true,
  };
};

export const fetchAllPages = async (api, url, { params = {}, size = 100, signal } = {}) => {
  const firstResponse = await api.get(url, {
    params: { ...params, page: 0, size },
    signal,
  });
  const firstPage = unwrapPage(firstResponse.data);
  if (firstPage.totalPages <= 1) {
    return firstPage.content;
  }

  const results = [...firstPage.content];
  for (let nextPage = 1; nextPage < firstPage.totalPages; nextPage += 1) {
    const response = await api.get(url, {
      params: { ...params, page: nextPage, size },
      signal,
    });
    results.push(...unwrapPage(response.data).content);
  }
  return results;
};
