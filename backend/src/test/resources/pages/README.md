Test pages for link import. Written for these tests in the shapes recipe sites use; the recipes are
made up and no text is copied from any site.

- jsonld-graph.html: a JSON-LD @graph (as SEO plugins write it) with a Recipe beside other things,
  instructions in sections, HTML and entities inside strings, yield as a list, ISO durations.
- jsonld-array.html: a top-level JSON-LD array, @type as a list, instructions as one string with
  line breaks, ingredients under the old "ingredients" name.
- microdata.html: schema.org microdata with times in meta and time tags, steps as a list, and a
  nested author and rating whose names must not be taken for the recipe's.
- jsonld-broken-microdata.html: JSON-LD that doesn't parse, then good microdata to fall back on.
- no-recipe.html: an article with no recipe data at all.
