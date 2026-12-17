export default {
  catalog() {
    return {
      categories: [{ id: 'query', name: '信息查询' }],
      tools: [{
        id: 'lookup',
        name: '隐私信息查询',
        description: '输入 IP、域名或接口支持的查询内容，查看完整结构化结果',
        category: 'query',
        tags: ['IP', '域名', '查询'],
        keywords: ['privacy', 'lookup', 'ip'],
        featured: true,
        mode: 'recipe',
        recipe: {
          inputs: [{
            id: 'value', type: 'textField', label: '查询内容', required: true,
            placeholder: '例如 8.8.8.8', action: 'execute'
          }],
          request: {
            method: 'GET',
            url: 'https://privacy.aiuys.com/api/query?value={value}',
            headers: { Accept: 'application/json' },
            responseType: 'json',
            timeoutMs: 30000,
            retries: 0,
            followRedirects: true
          },
          extract: { type: 'jsonpath', rule: '$' },
          output: { type: 'json', title: '查询结果', copy: true, share: true }
        }
      }]
    };
  }
};
